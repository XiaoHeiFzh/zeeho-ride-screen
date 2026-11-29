package io.github.shaonialife.carptocar.zeeho;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;

/** Retry one transient PXC handshake failure; protocol rejection is final. */
public final class ZeehoRetryPolicy {
    private ZeehoRetryPolicy() {}
    public static boolean shouldRetryHandshake(int attempt, IOException error) {
        return attempt == 1 && (error instanceof ConnectException || error instanceof SocketTimeoutException);
    }
}
