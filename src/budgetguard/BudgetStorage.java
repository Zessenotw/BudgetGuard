package budgetguard;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class BudgetStorage {
    private final Path filePath;

    public BudgetStorage() { this("budget_data.txt"); }

    public BudgetStorage(String fileName) { this.filePath = Paths.get(fileName); }

    public Path getFilePath() { return filePath; }

    public void save(BudgetManager manager) throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("DAYS|" + AppClock.getOffsetDays());
        lines.add("POOL|" + plain(manager.getUnallocatedBudget()));
        lines.add("SAVINGS|" + plain(manager.getSavings()));

        for (BudgetCategory cat : manager.getCategories()) {
            if (cat instanceof FlexibleCategory flex) {
                lines.add(String.join("|", "FLEXIBLE", clean(flex.getName()),
                        plain(flex.getBalance()), plain(flex.getInitialAllocation()), plain(flex.getDailyLimit()),
                        plain(flex.getSpentToday()), String.valueOf(flex.getLastSpendDate()),
                        String.valueOf(flex.getConsecutiveWarningDays())));
            } else {
                lines.add(String.join("|", "FIXED", clean(cat.getName()),
                        plain(cat.getBalance()), plain(cat.getInitialAllocation())));
            }
        }
        lines.addAll(manager.getHistory().toStorageLines());

        Path tmp = filePath.resolveSibling(filePath.getFileName() + ".tmp");
        Files.write(tmp, lines, StandardCharsets.UTF_8);
        Files.move(tmp, filePath, StandardCopyOption.REPLACE_EXISTING);
    }

    public void load(BudgetManager manager) throws IOException {
        manager.getCategories().clear();
        manager.getHistory().clear();
        manager.setUnallocatedBudget(0.0);
        manager.setSavings(0.0);
        AppClock.setOffsetDays(0);
        if (!Files.exists(filePath)) return;

        List<String> txLines = new ArrayList<>();
        for (String line : Files.readAllLines(filePath, StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            String[] p = line.split("\\|", -1);

            switch (p[0]) {
                case "POOL" -> {
                    if (p.length >= 2) manager.setUnallocatedBudget(num(p[1], 0.0));
                }
                case "DAYS" -> {
                    if (p.length >= 2) AppClock.setOffsetDays((int) num(p[1], 0));
                }
                case "SAVINGS" -> {
                    if (p.length >= 2) manager.setSavings(num(p[1], 0.0));
                }
                case "FIXED" -> {
                    if (p.length >= 4) {
                        double balance = num(p[2], 0.0);
                        manager.addCategory(new FixedCategory(p[1], balance, num(p[3], balance)));
                    }
                }
                case "FLEXIBLE" -> {
                    if (p.length >= 5) {
                        double balance = num(p[2], 0.0);
                        FlexibleCategory flex = new FlexibleCategory(p[1], balance, num(p[3], balance), num(p[4], 0.0));
                        if (p.length >= 8) {
                            flex.restoreState(num(p[5], 0.0), date(p[6]), (int) num(p[7], 0));
                        }
                        manager.addCategory(flex);
                    }
                }
                case "TX" -> txLines.add(line);
                default -> {  }
            }
        }
        manager.getHistory().loadFromStorageLines(txLines);
    }

    private static double num(String s, double fallback) {
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return fallback; }
    }

    private static LocalDate date(String s) {
        try { return LocalDate.parse(s); } catch (RuntimeException e) { return AppClock.today(); }
    }

    private static String plain(double v) { return BigDecimal.valueOf(v).toPlainString(); }

    private static String clean(String s) {
        return s == null ? "" : s.replace('|', '/').replace('\n', ' ').replace('\r', ' ');
    }
}