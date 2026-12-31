package pt.psoft.g1.psoftg1.domains;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The gateway sends each request to C or Q. This is the second protection: a Q never accepts a change, and answers only
 * after it has the data. The header shows who answered.
 */
@Component @Profile("domains") @Order(Ordered.HIGHEST_PRECEDENCE)
public class RoleFilter extends OncePerRequestFilter {
    public static final String INSTANCE_HEADER = "X-LMS-Instance";
    private static final Set<String> READS = Set.of("GET", "HEAD", "OPTIONS");
    private final DomainContext context;
    private final ObjectProvider<DomainStartup> startup;
    public RoleFilter(DomainContext context, ObjectProvider<DomainStartup> startup) { this.context = context; this.startup = startup; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader(INSTANCE_HEADER, context.label());
        if (context.query()) {
            if (!READS.contains(request.getMethod())) {
                response.setHeader("Allow", "GET, HEAD");
                refuse(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "This instance only answers reads");
                return;
            }
            String path = request.getRequestURI();
            if (path.startsWith("/api/") && !path.startsWith("/api/system/") && !startup.getObject().ready()) {
                refuse(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "This instance is still receiving its data");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    // Not sendError: its error page passes through the security filters again, and the status would change to 401.
    private static void refuse(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"message\":\"" + message + "\"}");
    }
}
