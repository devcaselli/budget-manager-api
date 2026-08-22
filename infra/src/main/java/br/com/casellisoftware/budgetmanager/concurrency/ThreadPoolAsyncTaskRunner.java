package br.com.casellisoftware.budgetmanager.concurrency;

import br.com.casellisoftware.budgetmanager.application.shared.boundary.AsyncTaskRunnerPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.task.TaskExecutor;

/**
 * {@link AsyncTaskRunnerPort} adapter backed by a Spring {@link TaskExecutor} — see
 * {@code AsyncTaskExecutorBeanConfiguration} for the actual thread pool bean.
 *
 * <p>Added for Sword &amp; Shield Tema C post-review (MAJOR 2, {@code
 * ForgotPasswordUseCase}'s timing-oracle fix). Deliberately a thin wrapper: all pooling,
 * sizing, and rejection-handling policy lives on the injected {@link TaskExecutor} bean,
 * not here, so this class stays a pure protocol adapter — the same shape as every other
 * {@code *Port}-to-Spring-type adapter in this codebase (e.g. {@code
 * VerificationTokenRepositoryImpl} adapting {@link
 * br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort} to
 * {@code MongoTemplate}).</p>
 *
 * <p>Failures thrown by a submitted task are the task's own responsibility to handle (see
 * {@link AsyncTaskRunnerPort#execute} javadoc); this adapter does not add its own
 * try/catch around task execution, since {@link TaskExecutor#execute} runs the task on a
 * separate thread — an uncaught exception there cannot propagate back to this method's
 * caller regardless, and would otherwise only be visible via each pool thread's default
 * uncaught-exception handling (typically a stack trace on stderr with no further context).
 * Callers that want a real audit trail on failure (e.g. {@code ForgotPasswordUseCase})
 * already wrap their submitted {@code Runnable} in their own try/catch with a meaningful
 * log line — see its javadoc — so this adapter deliberately does not duplicate that
 * concern with a generic, context-free fallback log.</p>
 */
public class ThreadPoolAsyncTaskRunner implements AsyncTaskRunnerPort {

    private static final Logger log = LoggerFactory.getLogger(ThreadPoolAsyncTaskRunner.class);

    private final TaskExecutor taskExecutor;

    public ThreadPoolAsyncTaskRunner(TaskExecutor taskExecutor) {
        this.taskExecutor = taskExecutor;
    }

    @Override
    public void execute(Runnable task) {
        try {
            taskExecutor.execute(task);
        } catch (RuntimeException e) {
            // Submission itself can fail (e.g. pool exhausted + reject policy raises) even
            // though the task never ran. This is genuinely different from a failure INSIDE
            // the task (which the task itself must catch) — logged here since it is the
            // only place that can observe it.
            log.error("Failed to submit task for async execution: {}", e.getMessage(), e);
        }
    }
}
