package budgetguard;

import java.math.BigDecimal;
import java.time.LocalDate;

public class Transaction {
    private final LocalDate timestamp;
    private final String categoryName;
    private final double amount;
    private final String note;
    private final boolean transfer;

    public Transaction(LocalDate timestamp, String categoryName, double amount, String note) {
        this(timestamp, categoryName, amount, note, false);
    }

    public Transaction(LocalDate timestamp, String categoryName, double amount, String note, boolean transfer) {
        this.transfer = transfer;
        this.timestamp = (timestamp != null) ? timestamp : AppClock.today();
        this.categoryName = (categoryName != null) ? categoryName.trim() : "";
        this.amount = amount;
        this.note = (note != null) ? note.trim() : "";
    }

    public LocalDate getTimestamp() { return timestamp; }
    public String getCategoryName() { return categoryName; }
    public double getAmount() { return amount; }
    public String getNote() { return note; }
    public boolean isTransfer() { return transfer; }

    public String toStorageLine() {
        return String.join("|", "TX", timestamp.toString(), clean(categoryName),
                BigDecimal.valueOf(amount).toPlainString(), clean(note), transfer ? "T" : "E");
    }

    public static Transaction fromStorageLine(String line) {
        if (line == null) return null;
        String[] p = line.split("\\|", -1);
        if (p.length < 5 || !"TX".equals(p[0])) return null;
        try {
            return new Transaction(LocalDate.parse(p[1]), p[2], Double.parseDouble(p[3]), p[4],
                    p.length >= 6 && "T".equals(p[5]));
        } catch (RuntimeException e) {
            return null;
        }
    }

    public String toCsvRow() {
        return String.join(",", timestamp.toString(), csv(categoryName), transfer ? "Transfer" : "Expense",
                String.format(java.util.Locale.ROOT, "%.2f", amount), csv(note));
    }

    public static String csv(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private static String clean(String s) {
        return s.replace('|', '/').replace('\n', ' ').replace('\r', ' ');
    }
}