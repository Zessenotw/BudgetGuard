package budgetguard;

import java.time.LocalDate;

public class FlexibleCategory extends BudgetCategory {
    public static final int WARNING_STREAK_DAYS = 3;

    public static final String WARNING_TEXT =
            "Warning: You have been spending over the limit. Please manage your purchases.";

    private double dailyLimit;
    private double spentToday;
    private LocalDate lastSpendDate;
    private int consecutiveWarningDays;

    public FlexibleCategory(String name, double balance, double dailyLimit) {
        this(name, balance, balance, dailyLimit);
    }

    public FlexibleCategory(String name, double balance, double initialAllocation, double dailyLimit) {
        super(name, balance, initialAllocation);
        this.dailyLimit = Math.max(0.0, dailyLimit);
        this.spentToday = 0.0;
        this.lastSpendDate = AppClock.today();
        this.consecutiveWarningDays = 0;
    }

    @Override
    public boolean canMoveFundsOut() { return true; }

    @Override
    public String getType() { return "FLEXIBLE"; }

    public boolean isDailyLimitActive() { return dailyLimit > 0.0; }
    public double getDailyLimit() { return dailyLimit; }
    public void setDailyLimit(double dailyLimit) { this.dailyLimit = Math.max(0.0, dailyLimit); }

    public double getSpentToday() {
        refreshDay(AppClock.today());
        return spentToday;
    }

    public int getConsecutiveWarningDays() {
        refreshDay(AppClock.today());
        return consecutiveWarningDays;
    }

    public LocalDate getLastSpendDate() { return lastSpendDate; }

    public boolean isWarningActive() {
        int days = getConsecutiveWarningDays() + (isOverDailyLimit() ? 1 : 0);
        return days >= WARNING_STREAK_DAYS;
    }

    public boolean isOverDailyLimit() {
        return isDailyLimitActive() && getSpentToday() > dailyLimit;
    }

    public void restoreState(double spentToday, LocalDate lastSpendDate, int consecutiveWarningDays) {
        this.spentToday = Math.max(0.0, spentToday);
        this.lastSpendDate = (lastSpendDate != null) ? lastSpendDate : AppClock.today();
        this.consecutiveWarningDays = Math.max(0, consecutiveWarningDays);
    }

    public void refreshDay(LocalDate today) {
        LocalDate current = (today != null) ? today : AppClock.today();
        if (lastSpendDate == null) {
            lastSpendDate = current;
            return;
        }
        if (current.isAfter(lastSpendDate)) {
            boolean wasOver = dailyLimit > 0.0 && spentToday > dailyLimit;
            int streakEndingYesterday = wasOver ? consecutiveWarningDays + 1 : 0;
            boolean nextDay = lastSpendDate.plusDays(1).equals(current);
            consecutiveWarningDays = nextDay ? streakEndingYesterday : 0;
            spentToday = 0.0;
            lastSpendDate = current;
        }
    }

    @Override
    public void startNewCycle(double allocation) {
        super.startNewCycle(allocation);
        spentToday = 0.0;
        consecutiveWarningDays = 0;
        lastSpendDate = AppClock.today();
    }

    @Override
    public String getHealthStatus() {
        return isWarningActive() ? "RED" : super.getHealthStatus();
    }

    @Override
    public ActionResult spend(double amount, LocalDate date) {
        LocalDate txDate = (date != null) ? date : AppClock.today();
        refreshDay(txDate);

        if (amount <= 0) {
            return ActionResult.fail("Invalid amount.");
        }
        if (!deductFunds(amount)) {
            return ActionResult.fail("Insufficient balance in flexible category '" + getName() + "'.");
        }
        if (txDate.equals(lastSpendDate)) {
            spentToday += amount;
        }

        if (dailyLimit > 0.0 && spentToday > dailyLimit) {
            int days = consecutiveWarningDays + 1;
            if (days >= WARNING_STREAK_DAYS) {
                return ActionResult.warning(WARNING_TEXT);
            }
            return ActionResult.ok("Expense logged under '" + getName() + "'. Over today\u2019s limit.");
        }
        return ActionResult.ok("Expense logged under flexible category '" + getName() + "'.");
    }
}