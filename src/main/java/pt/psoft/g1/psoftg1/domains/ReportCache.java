package pt.psoft.g1.psoftg1.domains;

import jakarta.servlet.http.HttpServletRequest;
import java.util.concurrent.ConcurrentHashMap;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Keeps the answer of the Top 5 and of the reports for a short time in each Q (PERF-03). They are the most expensive reads, are
 * equal for every user, and change little in a minute. When the time ends, one request calculates and the others wait for it.
 */
@Aspect @Component @Profile("domains") @QuerySide
public class ReportCache {
    private static final int MAX_REPORTS = 500;
    private static class Report { Object answer; long validUntil; }
    private final ConcurrentHashMap<String, Report> reports = new ConcurrentHashMap<>();
    private final HttpServletRequest request;
    private final long milliseconds;
    public ReportCache(HttpServletRequest request, @Value("${lms.reports.cache-seconds:60}") long seconds) {
        this.request = request; this.milliseconds = seconds * 1000;
    }

    @Around("execution(* pt.psoft.g1.psoftg1.bookmanagement.api.BookController.getTop5BooksLent(..)) || "
            + "execution(* pt.psoft.g1.psoftg1.authormanagement.api.AuthorController.getTop5(..)) || "
            + "execution(* pt.psoft.g1.psoftg1.readermanagement.api.ReaderController.getTop*(..)) || "
            + "execution(* pt.psoft.g1.psoftg1.lendingmanagement.api.LendingController.getAvgDuration(..)) || "
            + "execution(* pt.psoft.g1.psoftg1.genremanagement.api.GenreController.getTop*(..)) || "
            + "execution(* pt.psoft.g1.psoftg1.genremanagement.api.GenreController.getLendings*(..))")
    public Object keep(ProceedingJoinPoint call) throws Throwable {
        // The address has the parameters of the report, and the host that appears in its links.
        String key = request.getRequestURL() + "?" + request.getQueryString();
        if (reports.size() >= MAX_REPORTS) reports.clear();
        var report = reports.computeIfAbsent(key, k -> new Report());
        synchronized (report) {
            if (System.currentTimeMillis() >= report.validUntil) {
                report.answer = call.proceed();
                report.validUntil = System.currentTimeMillis() + milliseconds;
            }
            return report.answer;
        }
    }
}
