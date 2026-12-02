package budgetguard;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;

public class BudgetServer {
    private static final int PORT = 8080;

    private final BudgetManager manager = new BudgetManager();
    private final BudgetStorage storage = new BudgetStorage("budget_data.txt");
    private final Path webDir = Paths.get("web").toAbsolutePath().normalize();

    public static void main(String[] args) throws IOException {
        new BudgetServer().start();
    }

    private void start() throws IOException {
        try {
            storage.load(manager);
        } catch (IOException e) {
            System.out.println("Could not load saved data: " + e.getMessage());
        }
        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.createContext("/api/", this::handleApi);
        server.createContext("/", this::handleStatic);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();

        System.out.println("BudgetGuard running. Web folder: " + webDir);
        System.out.println("On this computer: http://localhost:" + PORT);
        for (String ip : lanAddresses()) {
            System.out.println("On your phone (same Wi-Fi): http://" + ip + ":" + PORT);
        }
    }

    private void handleApi(HttpExchange ex) throws IOException {
        try {
            synchronized (manager) {
                String path = ex.getRequestURI().getPath();
                Map<String, String> p = params(ex);
                switch (path) {
                    case "/api/state" -> sendJson(ex, 200, stateJson());
                    case "/api/budget" -> done(ex, manager.setupMonthlyBudget(num(p, "total")));
                    case "/api/category" -> {
                        String name = p.getOrDefault("name", "");
                        double alloc = num(p, "allocation");
                        done(ex, "FIXED".equalsIgnoreCase(p.get("type"))
                                ? manager.createFixedCategory(name, alloc)
                                : manager.createFlexibleCategory(name, alloc, Math.max(0, num(p, "dailyLimit"))));
                    }
                    case "/api/allocate" -> done(ex, manager.allocateFromPool(p.get("name"), num(p, "amount")));
                    case "/api/nextday" -> done(ex, manager.nextDay());
                    case "/api/tosavings" -> done(ex, manager.moveToSavings(num(p, "amount")));
                    case "/api/fromsavings" -> done(ex, manager.withdrawFromSavings(num(p, "amount")));
                    case "/api/delete" -> done(ex, manager.deleteCategory(p.get("name")));
                    case "/api/reset" -> done(ex, manager.resetAll());
                    case "/api/expense" -> done(ex, manager.logExpense(p.get("category"), num(p, "amount"),
                            p.getOrDefault("note", ""), AppClock.today()));
                    case "/api/reallocate" -> done(ex, manager.reallocateFunds(p.get("from"), p.get("to"), num(p, "amount")));
                    case "/api/newmonth" -> done(ex, manager.startNewMonth(num(p, "total"), Paths.get("archive")));
                    case "/api/export" -> export(ex);
                    default -> sendJson(ex, 404, result(ActionResult.fail("Unknown request.")));
                }
            }
        } catch (IOException e) {
            sendJson(ex, 500, result(ActionResult.fail("File error: " + e.getMessage())));
        } catch (RuntimeException e) {
            sendJson(ex, 500, result(ActionResult.fail("Something went wrong: " + e.getMessage())));
        }
    }

    private void done(HttpExchange ex, ActionResult r) throws IOException {
        if (r.isSuccess()) storage.save(manager);
        sendJson(ex, 200, result(r));
    }

    private void export(HttpExchange ex) throws IOException {
        YearMonth ym = YearMonth.from(AppClock.today());
        String name = String.format("budget_report_%d_%02d.csv", ym.getYear(), ym.getMonthValue());
        Path file = manager.exportMonthlyCsv(ym, Paths.get("reports", name));
        byte[] bytes = Files.readAllBytes(file);
        ex.getResponseHeaders().set("Content-Type", "text/csv; charset=utf-8");
        ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + name + "\"");
        ex.sendResponseHeaders(200, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }

    private String stateJson() {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"totalBudget\":").append(n(manager.getTotalBudget()));
        sb.append(",\"unallocated\":").append(n(manager.getUnallocatedBudget()));
        sb.append(",\"today\":").append(q(AppClock.today().toString()));
        sb.append(",\"savings\":").append(n(manager.getSavings()));
        sb.append(",\"totalUsed\":").append(n(manager.getTotalUsed()));
        sb.append(",\"warnDays\":").append(FlexibleCategory.WARNING_STREAK_DAYS);
        sb.append(",\"categories\":[");
        boolean first = true;
        for (BudgetCategory c : manager.getCategories()) {
            if (!first) sb.append(',');
            first = false;
            sb.append("{\"name\":").append(q(c.getName()))
              .append(",\"type\":").append(q(c.getType()))
              .append(",\"balance\":").append(n(c.getBalance()))
              .append(",\"allocation\":").append(n(c.getInitialAllocation()))
              .append(",\"used\":").append(n(c.getUsedAmount()))
              .append(",\"pct\":").append(String.format(Locale.ROOT, "%.1f", c.getUsagePercentage()))
              .append(",\"health\":").append(q(c.getHealthStatus()))
              .append(",\"status\":").append(q(c.getStatusText()))
              .append(",\"canMoveOut\":").append(c.canMoveFundsOut());
            if (c instanceof FlexibleCategory f) {
                sb.append(",\"dailyLimit\":").append(n(f.getDailyLimit()))
                  .append(",\"spentToday\":").append(n(f.getSpentToday()))
                  .append(",\"overLimit\":").append(f.isOverDailyLimit())
                  .append(",\"warnActive\":").append(f.isWarningActive())
                  .append(",\"streak\":").append(f.getConsecutiveWarningDays());
            }
            sb.append('}');
        }
        sb.append("],\"transactions\":[");
        List<Transaction> all = manager.getHistory().getAll();
        for (int i = all.size() - 1; i >= 0; i--) {
            Transaction t = all.get(i);
            if (i != all.size() - 1) sb.append(',');
            sb.append("{\"date\":").append(q(t.getTimestamp().toString()))
              .append(",\"category\":").append(q(t.getCategoryName()))
              .append(",\"amount\":").append(n(t.getAmount()))
              .append(",\"note\":").append(q(t.getNote()))
              .append(",\"transfer\":").append(t.isTransfer()).append('}');
        }
        return sb.append("]}").toString();
    }

    private static String result(ActionResult r) {
        return "{\"success\":" + r.isSuccess() + ",\"warning\":" + r.isWarning() + ",\"message\":" + q(r.getMessage()) + "}";
    }

    private void handleStatic(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        if (path.equals("/")) path = "/index.html";
        Path file = webDir.resolve(path.substring(1)).normalize();
        if (!file.startsWith(webDir) || !Files.isRegularFile(file)) {
            byte[] msg = "Not found".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(404, msg.length);
            ex.getResponseBody().write(msg);
            ex.close();
            return;
        }
        byte[] bytes = Files.readAllBytes(file);
        ex.getResponseHeaders().set("Content-Type", contentType(file.toString()));
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        ex.sendResponseHeaders(200, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }

    private static String contentType(String f) {
        if (f.endsWith(".html")) return "text/html; charset=utf-8";
        if (f.endsWith(".js")) return "text/javascript; charset=utf-8";
        if (f.endsWith(".svg")) return "image/svg+xml";
        if (f.endsWith(".webmanifest") || f.endsWith(".json")) return "application/manifest+json";
        return "application/octet-stream";
    }

    private static Map<String, String> params(HttpExchange ex) throws IOException {
        Map<String, String> map = new HashMap<>();
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String query = ex.getRequestURI().getRawQuery();
        for (String s : new String[]{body, query == null ? "" : query}) {
            for (String pair : s.split("&")) {
                if (pair.isEmpty()) continue;
                int i = pair.indexOf('=');
                String k = URLDecoder.decode(i < 0 ? pair : pair.substring(0, i), StandardCharsets.UTF_8);
                String v = i < 0 ? "" : URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }

    private static double num(Map<String, String> p, String key) {
        try {
            return Double.parseDouble(p.getOrDefault(key, "").replace(",", "").trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void sendJson(HttpExchange ex, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }

    private static String n(double v) { return BigDecimal.valueOf(v).toPlainString(); }

    private static String q(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : (s == null ? "" : s).toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c < 0x20 ? " " : String.valueOf(c));
            }
        }
        return sb.append('"').toString();
    }

    private static List<String> lanAddresses() {
        List<String> out = new java.util.ArrayList<>();
        try {
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            for (NetworkInterface nic : Collections.list(nics)) {
                if (!nic.isUp() || nic.isLoopback() || nic.isVirtual()) continue;
                for (InetAddress a : Collections.list(nic.getInetAddresses())) {
                    if (a instanceof java.net.Inet4Address) out.add(a.getHostAddress());
                }
            }
        } catch (IOException ignored) { }
        return out;
    }
}