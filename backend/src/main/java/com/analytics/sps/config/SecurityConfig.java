package com.analytics.sps.config;

import com.analytics.sps.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.lang.NonNull;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.DelegatingAuthenticationEntryPoint;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.LinkedHashMap;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public UserDetailsService userDetailsService(UserRepository users) {
        return email -> users.findByEmail(email)
                .map(u -> User.withUsername(u.getEmail())
                        .password(u.getPassword())
                        .roles(u.getRole().name())
                        .disabled(!u.isEnabled())
                        .build())
                .orElseThrow(() -> new UsernameNotFoundException("No user with email " + email));
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/login.html", "/css/**", "/js/**", "/favicon.ico", "/favicon.svg", "/error").permitAll()
                .requestMatchers("/api/upload/**", "/api/predictions/run", "/api/analytics/**").hasAnyRole("FACULTY", "ADMIN")
                .requestMatchers("/api/students/**").authenticated()
                .anyRequest().authenticated())

            // CSRF is switched off for /api/** only. That's a deliberate,
            // scoped simplification: the REST layer is called by our own
            // same-origin JS with the session cookie, and keeping it
            // token-free keeps the fetch wrapper and curl testing simple.
            // The login and logout forms keep full CSRF protection.
            //
            // The pages are plain static HTML, so there's no template engine to
            // put the token into the form. Instead the token goes into a
            // readable XSRF-TOKEN cookie and the page copies it into the form
            // on submit. We use the plain (non-XOR) request handler because the
            // form sends the raw cookie value back.
            .csrf(csrf -> csrf
                .ignoringRequestMatchers("/api/**")
                .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
            .addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class)

            .formLogin(form -> form
                .loginPage("/login.html")
                .loginProcessingUrl("/login")
                .usernameParameter("email")
                .defaultSuccessUrl("/dashboard.html", true)
                .failureUrl("/login.html?error")
                .permitAll())

            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/login.html?logout")
                .deleteCookies("JSESSIONID"))

            // Not logged in: pages redirect to the login form, API calls get a
            // plain 401. Otherwise an expired session makes fetch() quietly
            // follow the redirect and get the login page's HTML back, which
            // api.js can't do anything sensible with.
            .exceptionHandling(ex -> ex.authenticationEntryPoint(notLoggedInHandler()));

        return http.build();
    }

    private AuthenticationEntryPoint notLoggedInHandler() {
        var byPath = new LinkedHashMap<RequestMatcher, AuthenticationEntryPoint>();
        byPath.put(new AntPathRequestMatcher("/api/**"), new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED));
        var handler = new DelegatingAuthenticationEntryPoint(byPath);
        handler.setDefaultEntryPoint(new LoginUrlAuthenticationEntryPoint("/login.html"));
        return handler;
    }

    /**
     * Spring Security 6 creates the CSRF token lazily, so the cookie would only
     * appear after something asked for the token - which a static page never
     * does. Touching it here makes sure every page load sets the cookie.
     */
    private static final class CsrfCookieFilter extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                        @NonNull FilterChain chain)
                throws ServletException, IOException {
            CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
            if (token != null) {
                token.getToken();
            }
            chain.doFilter(request, response);
        }
    }
}
