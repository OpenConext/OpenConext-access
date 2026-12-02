package access.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Server side safeguard for the <code>config.demo_login_only</code> feature toggle. When the login buttons are
 * hidden in the UI, the OAuth2 login flow (start and callback) is rejected, so no new authenticated sessions can be created.
 */
public class DemoLoginOnlyFilter extends OncePerRequestFilter {

    private static final Log LOG = LogFactory.getLog(DemoLoginOnlyFilter.class);

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return !(path.startsWith("/oauth2/authorization/") || path.startsWith("/login/oauth2/code/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        LOG.warn("Login rejected, demo_login_only is enabled: " + request.getRequestURI());
        response.sendError(HttpServletResponse.SC_FORBIDDEN, "Login is disabled");
    }
}
