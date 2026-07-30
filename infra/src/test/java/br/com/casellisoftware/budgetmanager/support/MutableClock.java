package br.com.casellisoftware.budgetmanager.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Test-only {@link Clock} whose {@code instant()} can be advanced explicitly between
 * repository {@code save()} calls, replacing {@code Thread.sleep(...)}-based "wait for real
 * time to pass" tests with exact, deterministic {@code updatedAt} assertions.
 *
 * <p>Used as a {@code @Bean}-overriding {@link Clock} in {@code *RepositoryImplTest} classes
 * where {@code save()} stamps {@code updatedAt} via {@code Instant.now(clock)} on every call —
 * advancing the clock between two saves lets the test assert exact equality on the new
 * timestamp instead of merely "is after".</p>
 */
public final class MutableClock extends Clock {

    private final AtomicReference<Instant> current;
    private final ZoneId zone;

    private MutableClock(Instant start, ZoneId zone) {
        this.current = new AtomicReference<>(Objects.requireNonNull(start, "start must not be null"));
        this.zone = Objects.requireNonNull(zone, "zone must not be null");
    }

    public static MutableClock startingAt(Instant start) {
        return new MutableClock(start, ZoneId.systemDefault());
    }

    public void advance(Duration duration) {
        current.updateAndGet(instant -> instant.plus(duration));
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId newZone) {
        return new MutableClock(current.get(), newZone);
    }

    @Override
    public Instant instant() {
        return current.get();
    }
}
