package pt.psoft.g1.psoftg1.domains;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ReportCacheTest {
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/readers/top5ByGenre");
    private final ProceedingJoinPoint calculation = mock(ProceedingJoinPoint.class);

    @Test void theSameReportIsCalculatedOnce() throws Throwable {
        var cache = new ReportCache(request, 60);
        when(calculation.proceed()).thenReturn("first", "second");
        request.setQueryString("genre=A");
        assertEquals("first", cache.keep(calculation));
        assertEquals("first", cache.keep(calculation));
        verify(calculation, times(1)).proceed();
    }
    @Test void otherParametersAreAnotherReport() throws Throwable {
        var cache = new ReportCache(request, 60);
        when(calculation.proceed()).thenReturn("genre A", "genre B");
        request.setQueryString("genre=A");
        assertEquals("genre A", cache.keep(calculation));
        request.setQueryString("genre=B");
        assertEquals("genre B", cache.keep(calculation));
    }
    @Test void zeroSecondsCalculatesEveryTime() throws Throwable {
        var cache = new ReportCache(request, 0);
        when(calculation.proceed()).thenReturn("first", "second");
        cache.keep(calculation);
        assertEquals("second", cache.keep(calculation));
    }
    @Test void anErrorIsNotKept() throws Throwable {
        var cache = new ReportCache(request, 60);
        when(calculation.proceed()).thenThrow(new IllegalStateException("no data yet")).thenReturn("report");
        assertThrows(IllegalStateException.class, () -> cache.keep(calculation));
        assertEquals("report", cache.keep(calculation));
    }
}
