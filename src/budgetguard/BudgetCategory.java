package budgetguard;

import java.time.LocalDate;

public abstract class BudgetCategory {
    private final String name;
    private double balance;
    private double initialAllocation;

    public BudgetCategory(String name, double balance) {
        this(name, balance, balance);
    }

    public BudgetCategory(String name, double balance, double initialAllocation) {
        this.name = (name != null) ? name.trim() : "";
        this.balance = Math.max(0.0, balance);
        this.initialAllocation = Math.max(0.0, initialAllocation);
    }

    public String getName() { return name; }
    public double getBalance() { return balance; }
    public void setBalance(double balance) { this.balance = Math.max(0.0, balance); }
    public double getInitialAllocation() { return initialAllocation; }
    public void setInitialAllocation(double v) { this.initialAllocation = Math.max(0.0, v); }

    public void addFunds(double amount) {
        if (amount > 0) {
            this.balance += amount;
            this.initialAllocation += amount;
        }
    }

    public boolean deductFunds(double amount) {
        if (amount <= 0 || amount > this.balance) {
            return false;
        }
        this.balance -= amount;
        return true;
    }

    public boolean removeFunds(double amount) {
        if (amount <= 0 || amount > this.balance) {
            return false;
        }
        this.balance -= amount;
        this.initialAllocation = Math.max(0.0, this.initialAllocation - amount);
        return true;
    }

    public void startNewCycle(double allocation) {
        this.initialAllocation = Math.max(0.0, allocation);
        this.balance = this.initialAllocation;
    }

    public double getUsedAmount() {
        return Math.max(0.0, initialAllocation - balance);
    }

    public double getUsagePercentage() {
        if (initialAllocation <= 0.0) {
            return (balance <= 0.0 && initialAllocation == 0.0) ? 0.0 : 100.0;
        }
        return (getUsedAmount() / initialAllocation) * 100.0;
    }

    public String getHealthStatus() {
        double pct = getUsagePercentage();
        if (pct > 90.0) return "RED";
        if (pct >= 70.0) return "YELLOW";
        return "GREEN";
    }

    public String getStatusText() {
        return switch (getHealthStatus()) {
            case "RED" -> "Needs attention";
            case "YELLOW" -> "Getting close";
            default -> "On track";
        };
    }

    public abstract boolean canMoveFundsOut();

    public abstract String getType();

    public abstract ActionResult spend(double amount, LocalDate date);
}