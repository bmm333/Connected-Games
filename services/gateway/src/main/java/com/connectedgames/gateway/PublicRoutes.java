package com.connectedgames.gateway;


import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;

final class PublicRoutes{
    static final RequestMatcher TOKEN_IGNORED = new OrRequestMatcher(
        post("/api/identity/sessions"),
        post("/api/identity/sessions/guest"),
        post("/api/identity/sessions/refresh"),
        post("/api/identity/devices/pair"),
        get("/api/identity/.well-known/jwks.json")
    );
    static final RequestMatcher TOKEN_OPTIONAL = new OrRequestMatcher(
            post("/api/identity/users"),
            get("/api/catalog/tables/by-code/*"),
            get("/api/match/tables/*/current-match"),
            get("/api/match/tables/*/live"),
            get("/api/match/matches/*"),
            get("/api/match/matches/*/timeline")
    );

    static final RequestMatcher RATE_LIMITED = new OrRequestMatcher(
            post("/api/identity/sessions"),
            post("/api/identity/sessions/guest"),
            post("/api/identity/sessions/refresh"),
            post("/api/identity/users"),
            post("/api/identity/devices/pair"),
            post("/api/match/tables/*/seats"));

    private PublicRoutes(){

    }
    private static RequestMatcher get(String pattern){
        return PathPatternRequestMatcher.pathPattern(HttpMethod.GET,pattern);
    }
    private static RequestMatcher post(String pattern){
        return PathPatternRequestMatcher.pathPattern(HttpMethod.POST,pattern);
    }
}
