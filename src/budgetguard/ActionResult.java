package budgetguard;

public final class ActionResult {
    private final boolean success;
    private final boolean warning;
    private final String message;

    private ActionResult(boolean success, boolean warning, String message) {
        this.success = success;
        this.warning = warning;
        this.message = message;
    }

    public static ActionResult ok(String message) { return new ActionResult(true, false, message); }
    public static ActionResult warning(String message) { return new ActionResult(true, true, message); }
    public static ActionResult fail(String message) { return new ActionResult(false, false, message); }

    public boolean isSuccess() { return success; }
    public boolean isWarning() { return warning; }
    public String getMessage() { return message; }

    @Override
    public String toString() { return message; }
}