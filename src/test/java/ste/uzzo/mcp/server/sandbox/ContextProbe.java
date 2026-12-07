package ste.uzzo.mcp.server.sandbox;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;

/** Called from test tools: reports the call context the sandbox would see at that point. */
public final class ContextProbe {

    /** What the thread that outlived its call saw. */
    public static volatile String late;

    private static volatile CyclicBarrier barrier;
    private static volatile CountDownLatch release = new CountDownLatch(1);
    private static volatile CountDownLatch lateDone = new CountDownLatch(1);

    private ContextProbe() {
    }

    /** "session|agent|call|active", or "none" when the thread has no call context. */
    public static String describe() {
        return CallContext.current()
            .map(c -> c.sessionId() + "|" + c.agentId() + "|" + c.callId() + "|" + c.isActive())
            .orElse("none");
    }

    /** Makes the next {@code parties} callers of {@link #meet()} wait for each other. */
    public static void meetWith(int parties) {
        barrier = new CyclicBarrier(parties);
    }

    public static void meet() throws Exception {
        barrier.await();
    }

    public static void holdUntilReleased() throws Exception {
        release.await();
    }

    /** Starts a new round of {@link #holdUntilReleased()}; a latch is never replaced while a thread waits on it. */
    public static void reset() {
        release = new CountDownLatch(1);
        lateDone = new CountDownLatch(1);
        late = null;
    }

    public static void release() {
        release.countDown();
    }

    /** Called by the thread that outlived its call: what it sees now. */
    public static void recordLate() {
        late = describe();
        lateDone.countDown();
    }

    public static String awaitLate() throws InterruptedException {
        lateDone.await(10, java.util.concurrent.TimeUnit.SECONDS);
        return late;
    }
}
