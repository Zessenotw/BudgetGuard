package budgetguard;

import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;

public class Main {
    public static void main(String[] args) {
        BudgetManager manager = new BudgetManager();
        BudgetStorage storage = new BudgetStorage("budget_data.txt");

        try {
            storage.load(manager);
        } catch (IOException e) {
            System.out.println("Could not load saved data: " + e.getMessage());
        }

        if (manager.getCategories().isEmpty()) {
            manager.setupMonthlyBudget(5_000_000);
            manager.createFixedCategory("Rent", 1_500_000);
            manager.createFlexibleCategory("Food", 1_500_000, 50_000);
            manager.createFlexibleCategory("Entertainment", 500_000, 0);
        }

        System.out.println(manager.logExpense("Food", 60_000, "Lunch", LocalDate.now()));
        System.out.println(manager.reallocateFunds("Rent", "Entertainment", 50_000));
        System.out.println(manager.reallocateFunds("Food", "Entertainment", 50_000));
        System.out.println();
        System.out.println(manager.generateMonthlyReport(YearMonth.now()));

        try {
            storage.save(manager);
        } catch (IOException e) {
            System.out.println("Could not save data: " + e.getMessage());
        }
    }
}