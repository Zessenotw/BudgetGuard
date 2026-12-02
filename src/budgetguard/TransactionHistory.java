package budgetguard;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class TransactionHistory {
    private final List<Transaction> transactions = new ArrayList<>();

    public void addTransaction(Transaction tx) {
        if (tx != null) {
            transactions.add(tx);
        }
    }

    public Transaction recordExpense(String categoryName, double amount, String note, LocalDate date) {
        Transaction tx = new Transaction(date, categoryName, amount, note);
        transactions.add(tx);
        return tx;
    }

    public Transaction recordTransfer(String fromCategory, double amount, String note, LocalDate date) {
        Transaction tx = new Transaction(date, fromCategory, amount, note, true);
        transactions.add(tx);
        return tx;
    }

    public List<Transaction> getAll() {
        return Collections.unmodifiableList(transactions);
    }

    public List<Transaction> getByMonth(YearMonth month) {
        List<Transaction> result = new ArrayList<>();
        if (month == null) {
            return result;
        }
        for (Transaction tx : transactions) {
            if (YearMonth.from(tx.getTimestamp()).equals(month)) {
                result.add(tx);
            }
        }
        return result;
    }

    public List<Transaction> getByCategory(String categoryName) {
        List<Transaction> result = new ArrayList<>();
        if (categoryName == null) {
            return result;
        }
        String target = categoryName.trim();
        for (Transaction tx : transactions) {
            if (tx.getCategoryName().equalsIgnoreCase(target)) {
                result.add(tx);
            }
        }
        return result;
    }

    public double getTotalSpent(YearMonth month) {
        double total = 0.0;
        for (Transaction tx : getByMonth(month)) {
            if (tx.isTransfer()) continue;
            total += tx.getAmount();
        }
        return total;
    }

    public List<String> toStorageLines() {
        List<String> lines = new ArrayList<>();
        for (Transaction tx : transactions) {
            lines.add(tx.toStorageLine());
        }
        return lines;
    }

    public void loadFromStorageLines(List<String> lines) {
        transactions.clear();
        if (lines == null) {
            return;
        }
        for (String line : lines) {
            Transaction tx = Transaction.fromStorageLine(line);
            if (tx != null) {
                transactions.add(tx);
            }
        }
    }

    public void removeByCategory(String categoryName) {
        if (categoryName == null) {
            return;
        }
        String target = categoryName.trim();
        transactions.removeIf(tx -> tx.getCategoryName().equalsIgnoreCase(target));
    }

    public void clear() {
        transactions.clear();
    }
}