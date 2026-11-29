package io.github.shaonialife.carptocar.zeeho;

/** An old asynchronous worker may clear only the subscription it installed. */
public final class ZeehoSubscriptionSlot<T> {
    private Object token;
    private T value;

    public synchronized Object replace(T next) {
        token = new Object();
        value = next;
        return token;
    }

    public synchronized void clear(Object expectedToken) {
        if (token == expectedToken) { token = null; value = null; }
    }

    public synchronized T get() { return value; }
}
