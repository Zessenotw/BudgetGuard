package budgetguard;

import java.time.LocalDate;

public class FixedCategory extends BudgetCategory {
    public FixedCategory(String name, double balance) {
        super(name, balance, balance);
    }

    public FixedCategory(String name, double balance, double initialAllocation) {
        super(name, balance, initialAllocation);
    }

    @Override
    public boolean canMoveFundsOut() { return false; }

    @Override
    public String getType() { return "FIXED"; }

    @Override
    public String getHealthStatus() { return "NEUTRAL"; }

    @Override
    public String getStatusText() {
        if (getInitialAllocation() > 0 && getBalance() <= 0) return "Expenses paid";
        return getUsedAmount() > 0 ? "Partly paid" : "Not paid yet";
    }

    @Override
    public ActionResult spend(double amount, LocalDate date) {
        if (amount <= 0) {
            return ActionResult.fail("Invalid amount.");
        }
        if (!deductFunds(amount)) {
            return ActionResult.fail("Insufficient balance in fixed category '" + getName() + "'.");
        }
        return ActionResult.ok("Expense logged under fixed category '" + getName() + "'.");
    }
}