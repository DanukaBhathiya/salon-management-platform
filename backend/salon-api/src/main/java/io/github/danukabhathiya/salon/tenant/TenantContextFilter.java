package io.github.danukabhathiya.salon.tenant;

import io.github.danukabhathiya.salon.common.Problems;
import io.github.danukabhathiya.salon.user.User;
import io.github.danukabhathiya.salon.user.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rechecks the user, membership and roles in the database on every request, so a suspension applies
 * at once. The token only says which tenant the user wants to act in.
 */
public class TenantContextFilter extends OncePerRequestFilter {

    public static final String TENANT_CLAIM = "tid";

    private final TenantService tenants;
    private final UserRepository users;
    private final Problems problems;

    public TenantContextFilter(TenantService tenants, UserRepository users, Problems problems) {
        this.tenants = tenants;
        this.users = users;
        this.problems = problems;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken authentication)) {
            chain.doFilter(request, response);
            return;
        }
        var token = authentication.getToken();
        var userId = UUID.fromString(token.getSubject());
        if (!users.findById(userId).map(User::isActive).orElse(false)) {
            problems.write(response, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Please sign in again.");
            return;
        }
        var claimed = token.getClaimAsString(TENANT_CLAIM);
        var tenantId = claimed == null ? null : UUID.fromString(claimed);
        Set<TenantRole> roles = tenantId == null ? Set.of() : tenants.activeRoles(userId, tenantId);

        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new JwtAuthenticationToken(token,
                roles.stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r.name())).toList()));
        SecurityContextHolder.setContext(context);
        TenantContext.set(userId, roles.isEmpty() ? null : tenantId);
        try {
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }
}
