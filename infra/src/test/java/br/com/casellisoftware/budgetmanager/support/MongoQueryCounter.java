package br.com.casellisoftware.budgetmanager.support;

import com.mongodb.event.CommandStartedEvent;
import com.mongodb.event.CommandListener;
import com.mongodb.event.CommandSucceededEvent;
import com.mongodb.event.CommandFailedEvent;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test-only counter of MongoDB wire-protocol commands, used to lock in the Omega Viewer's
 * "no N+1" guarantee (D5 task — see {@code PaymentTraceResolver}'s javadoc on why this is the
 * feature's single largest N+1 risk) with a real assertion against a real driver, not a mock.
 *
 * <p>Registered as a {@link CommandListener} on the test {@code MongoClient} via
 * {@link MongoQueryCounterConfiguration}. Counts every command the driver sends to Mongo
 * ({@code find}, {@code aggregate}, {@code insert}, etc.) — {@code isMasterListenersExcluded}
 * filters out the driver's own connection-handshake/heartbeat chatter ({@code hello},
 * {@code isMaster}, {@code ping}, {@code endSessions}), which fire on pool churn independent of
 * anything a test does and would otherwise make the count nondeterministic across runs.</p>
 *
 * <p>Usage: {@code queryCounter.reset()} in {@code @BeforeEach} (or right before the HTTP call
 * under test), then read {@link #get()} after the call. Comparing the count across two
 * otherwise-identical scenarios that differ only in "how many payments/bullets/shares exist"
 * is what proves batch resolution — see the endpoint integration tests in
 * {@code br.com.casellisoftware.budgetmanager.rest.viewer}.</p>
 */
@Component
public class MongoQueryCounter implements CommandListener {

    /**
     * Commands the driver issues for connection lifecycle/monitoring, not on behalf of any
     * repository call. Must be excluded or the count becomes a function of connection-pool
     * timing instead of query behavior.
     */
    private static final Set<String> IGNORED_COMMANDS = Set.of(
            "hello", "isMaster", "ismaster", "ping", "endSessions", "buildInfo", "saslStart", "saslContinue"
    );

    private final AtomicInteger count = new AtomicInteger(0);

    @Override
    public void commandStarted(CommandStartedEvent event) {
        if (!IGNORED_COMMANDS.contains(event.getCommandName())) {
            count.incrementAndGet();
        }
    }

    @Override
    public void commandSucceeded(CommandSucceededEvent event) {
        // no-op: only command starts are counted, see class javadoc
    }

    @Override
    public void commandFailed(CommandFailedEvent event) {
        // no-op: only command starts are counted, see class javadoc
    }

    public void reset() {
        count.set(0);
    }

    public int get() {
        return count.get();
    }
}
