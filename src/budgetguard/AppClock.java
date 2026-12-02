package budgetguard;

import java.time.LocalDate;

public final class AppClock {
    private static int offsetDays = 0;

    private AppClock() { }

    public static synchronized LocalDate today() { return LocalDate.now().plusDays(offsetDays); }

    public static synchronized void advanceDays(int days) { offsetDays += Math.max(0, days); }

    public static synchronized int getOffsetDays() { return offsetDays; }

    public static synchronized void setOffsetDays(int days) { offsetDays = Math.max(0, days); }
}