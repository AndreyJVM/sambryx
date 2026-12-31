package mari.samba.core;

/** The remote mutation has started. Never replay the request automatically. */
public final class RestoreException extends SambaCommandException {
    public enum Stage {
        COPY,
        RETENTION,
        RESTART
    }

    private final Stage stage;

    public RestoreException(Stage stage, SambaCommandException cause) {
        super("Restore failed at " + stage + ". Inspect configuration and service before retrying.", cause);
        this.stage = stage;
    }

    public String code() {
        return "RESTORE_" + stage.name();
    }
}
