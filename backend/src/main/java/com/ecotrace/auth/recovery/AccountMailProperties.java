package com.ecotrace.auth.recovery;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.net.URI;

@ConfigurationProperties("app.account-mail")
public record AccountMailProperties(boolean enabled,String publicBaseUrl,String from) {
    public AccountMailProperties {
        if(publicBaseUrl==null)publicBaseUrl="http://localhost:5173";
        URI uri=URI.create(publicBaseUrl);
        if(!java.util.Set.of("http","https").contains(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null)throw new IllegalArgumentException("Invalid account mail public base URL");
        publicBaseUrl=publicBaseUrl.replaceAll("/+$","");
        if(from==null)from="noreply@ecotrace.test";
    }
}
