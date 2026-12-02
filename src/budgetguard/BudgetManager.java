package budgetguard;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class BudgetManager {
    private final List<BudgetCategory> categories = new ArrayList<>();
    private final TransactionHistory history = new TransactionHistory();
    private double unallocatedBudget = 0.0;
    private double savings = 0.0;

    public List<BudgetCategory> getCategories() { return categories; }
    public TransactionHistory getHistory() { return history; }

    public double getUnallocatedBudget() { return unallocatedBudget; }

    public void setUnallocatedBudget(double value) { this.unallocatedBudget = Math.max(0.0, value); }

    public double getSavings() { return savings; }

    public void setSavings(double value) { this.savings = Math.max(0.0, value); }

    public ActionResult moveToSavings(double amount) {
        if (amount <= 0) return ActionResult.fail("Amount must be greater than zero.");
        if (amount > unallocatedBudget) {
            return ActionResult.fail("Not enough unassigned budget (available: " + money(unallocatedBudget) + ").");
        }
        unallocatedBudget -= amount;
        savings += amount;
        return ActionResult.ok("Moved " + money(amount) + " to savings.");
    }

    public ActionResult withdrawFromSavings(double amount) {
        if (amount <= 0) return ActionResult.fail("Amount must be greater than zero.");
        if (amount > savings) {
            return ActionResult.fail("Not enough in savings (available: " + money(savings) + ").");
        }
        savings -= amount;
        unallocatedBudget += amount;
        return ActionResult.ok("Moved " + money(amount) + " from savings back to the unassigned budget.");
    }

    public double getTotalAllocated() {
        double sum = 0.0;
        for (BudgetCategory c : categories) sum += c.getInitialAllocation();
        return sum;
    }

    public double getTotalBudget() { return getTotalAllocated() + unallocatedBudget; }

    public double getTotalUsed() {
        double sum = 0.0;
        for (BudgetCategory c : categories) sum += c.getUsedAmount();
        return sum;
    }

    public ActionResult setupMonthlyBudget(double total) {
        if (total <= 0) {
            return ActionResult.fail("Budget must be greater than zero.");
        }
        double allocated = getTotalAllocated();
        if (total < allocated) {
            return ActionResult.fail("Budget is lower than what is already allocated (" + money(allocated) + ").");
        }
        unallocatedBudget = total - allocated;
        return ActionResult.ok("Budget set to " + money(total) + ".");
    }

    public void addCategory(BudgetCategory category) {
        if (category != null) {
            categories.add(category);
        }
    }

    public BudgetCategory findCategory(String name) {
        if (name == null) return null;
        String target = name.trim();
        for (BudgetCategory cat : categories) {
            if (cat.getName().equalsIgnoreCase(target)) return cat;
        }
        return null;
    }

    private ActionResult validateNewCategory(String name, double allocation) {
        if (name == null || name.isBlank()) return ActionResult.fail("Category name is required.");
        if (findCategory(name) != null) return ActionResult.fail("Category '" + name.trim() + "' already exists.");
        if (allocation < 0) return ActionResult.fail("Allocation cannot be negative.");
        if (allocation > unallocatedBudget) {
            return ActionResult.fail("Not enough unallocated budget (available: " + money(unallocatedBudget) + ").");
        }
        return null;
    }

    public ActionResult createFixedCategory(String name, double allocation) {
        ActionResult error = validateNewCategory(name, allocation);
        if (error != null) return error;
        categories.add(new FixedCategory(name, allocation));
        unallocatedBudget -= allocation;
        return ActionResult.ok("Fixed category '" + name.trim() + "' created.");
    }

    public ActionResult createFlexibleCategory(String name, double allocation, double dailyLimit) {
        ActionResult error = validateNewCategory(name, allocation);
        if (error != null) return error;
        categories.add(new FlexibleCategory(name, allocation, dailyLimit));
        unallocatedBudget -= allocation;
        return ActionResult.ok("Flexible category '" + name.trim() + "' created.");
    }

    public ActionResult allocateFromPool(String categoryName, double amount) {
        BudgetCategory cat = findCategory(categoryName);
        if (cat == null) return ActionResult.fail("Category not found: " + categoryName);
        if (amount <= 0) return ActionResult.fail("Amount must be greater than zero.");
        if (amount > unallocatedBudget) {
            return ActionResult.fail("Not enough unallocated budget (available: " + money(unallocatedBudget) + ").");
        }
        unallocatedBudget -= amount;
        cat.addFunds(amount);
        return ActionResult.ok("Added " + money(amount) + " to '" + cat.getName() + "'.");
    }

    public ActionResult deleteCategory(String name) {
        BudgetCategory cat = findCategory(name);
        if (cat == null) return ActionResult.fail("Category not found: " + name);
        double back = cat.getBalance();
        unallocatedBudget += back;
        categories.remove(cat);
        history.removeByCategory(cat.getName());
        return ActionResult.ok("Deleted '" + cat.getName() + "'. " + money(back) + " went back to the unassigned pool.");
    }

    public ActionResult nextDay() {
        AppClock.advanceDays(1);
        return ActionResult.ok("It is now " + AppClock.today() + " in the app.");
    }

    public ActionResult resetAll() {
        categories.clear();
        history.clear();
        unallocatedBudget = 0.0;
        savings = 0.0;
        AppClock.setOffsetDays(0);
        return ActionResult.ok("Everything was reset. Set a new budget to start over.");
    }

    public ActionResult logExpense(String categoryName, double amount, String note, LocalDate date) {
        BudgetCategory cat = findCategory(categoryName);
        if (cat == null) return ActionResult.fail("Category not found: " + categoryName);
        if (amount <= 0) return ActionResult.fail("Amount must be greater than zero.");

        LocalDate txDate = (date != null) ? date : AppClock.today();
        ActionResult result = cat.spend(amount, txDate);
        if (result.isSuccess()) {
            history.recordExpense(cat.getName(), amount, note, txDate);
        }
        return result;
    }

    public ActionResult reallocateFunds(String fromName, String toName, double amount) {
        if (amount <= 0) return ActionResult.fail("Transfer amount must be greater than zero.");
        BudgetCategory from = findCategory(fromName);
        BudgetCategory to = findCategory(toName);

        if (from == null || to == null) return ActionResult.fail("Source or destination category not found.");
        if (from == to) return ActionResult.fail("Cannot transfer to the same category.");
        if (!from.canMoveFundsOut()) {
            return ActionResult.fail("Cannot move funds out of fixed category '" + from.getName() + "'.");
        }
        if (!from.removeFunds(amount)) {
            return ActionResult.fail("Insufficient balance in '" + from.getName() + "'.");
        }
        to.addFunds(amount);
        history.recordTransfer(from.getName(), amount, "Moved from " + from.getName() + " to " + to.getName(), AppClock.today());
        return ActionResult.ok("Moved " + money(amount) + " from '" + from.getName() + "' to '" + to.getName() + "'.");
    }

    public String generateMonthlyReport(YearMonth month) {
        YearMonth target = (month != null) ? month : YearMonth.from(AppClock.today());
        StringBuilder sb = new StringBuilder();
        sb.append("=== BudgetGuard Monthly Report: ").append(target).append(" ===\n");
        sb.append("Total Budget: ").append(money(getTotalBudget())).append("\n");
        sb.append("Total Spent: ").append(money(history.getTotalSpent(target))).append("\n");
        sb.append("Unallocated: ").append(money(unallocatedBudget)).append("\n");
        sb.append("Savings: ").append(money(savings)).append("\n");
        sb.append("Transactions: ").append(history.getByMonth(target).size()).append("\n\nCategories:\n");
        for (BudgetCategory cat : categories) {
            sb.append(" - ").append(cat.getName())
              .append(" | Balance: ").append(money(cat.getBalance()))
              .append(" | Used: ").append(String.format(Locale.ROOT, "%.1f%%", cat.getUsagePercentage()))
              .append(" | Status: ").append(cat.getStatusText()).append("\n");
        }
        return sb.toString();
    }

    public String generateCsvReport(YearMonth month) {
        YearMonth target = (month != null) ? month : YearMonth.from(AppClock.today());
        return buildCsv("BudgetGuard Monthly Report " + target, history.getByMonth(target));
    }

    public Path exportMonthlyCsv(YearMonth month, Path file) throws IOException {
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        Files.writeString(file, generateCsvReport(month), StandardCharsets.UTF_8);
        return file;
    }

    private String buildCsv(String title, List<Transaction> txs) {
        StringBuilder sb = new StringBuilder();
        sb.append(Transaction.csv(title)).append('\n');
        sb.append("Total Budget,").append(num(getTotalBudget())).append('\n');
        sb.append("Total Spent,").append(num(getTotalUsed())).append('\n');
        sb.append("Unallocated,").append(num(unallocatedBudget)).append('\n');
        sb.append("Savings,").append(num(savings)).append("\n\n");
        sb.append("Category,Type,Allocated,Spent,Remaining,Used %,Status\n");
        for (BudgetCategory c : categories) {
            sb.append(Transaction.csv(c.getName())).append(',').append(c.getType()).append(',')
              .append(num(c.getInitialAllocation())).append(',').append(num(c.getUsedAmount())).append(',')
              .append(num(c.getBalance())).append(',')
              .append(String.format(Locale.ROOT, "%.1f", c.getUsagePercentage())).append(',')
              .append(Transaction.csv(c.getStatusText())).append('\n');
        }
        sb.append("\nDate,Category,Type,Amount,Note\n");
        for (Transaction tx : txs) sb.append(tx.toCsvRow()).append('\n');
        return sb.toString();
    }

    public ActionResult startNewMonth(double newTotal, Path archiveDir) throws IOException {
        double allocated = getTotalAllocated();
        if (newTotal < allocated) {
            return ActionResult.fail("New budget (" + money(newTotal) + ") is lower than the category allocations ("
                    + money(allocated) + ").");
        }
        List<Transaction> all = history.getAll();
        YearMonth label = all.isEmpty() ? YearMonth.from(AppClock.today()) : YearMonth.from(all.get(all.size() - 1).getTimestamp());
        Path file = archiveDir.resolve(String.format("budget_archive_%d_%02d.csv", label.getYear(), label.getMonthValue()));
        Files.createDirectories(archiveDir);
        int copy = 2;
        while (Files.exists(file)) {
            file = archiveDir.resolve(String.format("budget_archive_%d_%02d_%d.csv", label.getYear(), label.getMonthValue(), copy++));
        }
        Files.writeString(file, buildCsv("BudgetGuard Archive " + label, all), StandardCharsets.UTF_8);

        for (BudgetCategory c : categories) c.startNewCycle(c.getInitialAllocation());
        double rolled = unallocatedBudget;
        savings += rolled;
        unallocatedBudget = newTotal - allocated;
        history.clear();
        String extra = rolled > 0 ? " " + money(rolled) + " of unassigned budget moved to savings." : "";
        return ActionResult.ok("Archived last month to " + file + ". New month started." + extra);
    }

    private static String money(double v) { return String.format(Locale.ROOT, "%,.0f", v); }
    private static String num(double v) { return String.format(Locale.ROOT, "%.2f", v); }
}