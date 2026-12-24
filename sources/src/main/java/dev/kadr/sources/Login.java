package dev.kadr.sources;

/** Access to a server. Kept encrypted and out of every address and message. */
public record Login(String user, String password) {
    public static final Login NONE = new Login("", "");

    public boolean empty() {
        return user.isEmpty() && password.isEmpty();
    }

    @Override
    public String toString() {
        return "Login";
    }
}
