package com.connectedgames.gateway;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;


@Configuration
class ProxyConfiguration {

    private static final PathPattern LIVE=PathPatternParser.defaultInstance.parse("/api/match/tables/*/live");

    @Bean
    ClientHttpRequestFactory proxyRequestFactory(@Value("${gateway.http.connect-timeout}") Duration connectTimeout,
                                                 @Value("${gateway.http.read-timeout}") Duration readTimeout){
        HttpClient client=HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(connectTimeout)
                .build();
        JdkClientHttpRequestFactory bounded=new JdkClientHttpRequestFactory(client);
        bounded.setReadTimeout(readTimeout);
        JdkClientHttpRequestFactory open = new JdkClientHttpRequestFactory(client);
        return (uri,method) -> (isStream(uri)? open: bounded).createRequest(uri,method);
    }
    private static boolean isStream(URI uri) {
        return LIVE.matches(PathContainer.parsePath(uri.getRawPath()));
    }
    
}
