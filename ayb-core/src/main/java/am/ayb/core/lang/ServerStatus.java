package am.ayb.core.lang;

/** What the language server is doing right now, shown in the status bar. */
public record ServerStatus(State state, String message) {

    public enum State { STARTING, IMPORTING, READY, ERROR, STOPPED }

    public static ServerStatus of(State state, String message) {
        return new ServerStatus(state, message == null ? "" : message);
    }

    public boolean isReady() {
        return state == State.READY;
    }
}
