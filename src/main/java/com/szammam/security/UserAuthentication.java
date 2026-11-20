package com.szammam.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;

/** Authentication of a request with a valid access token of an active user. Authorities are {@code ROLE_<code>}. */
public class UserAuthentication extends AbstractAuthenticationToken {

    private final AuthUser user;

    public UserAuthentication(AuthUser user) {
        super(AuthorityUtils.createAuthorityList(user.roles().stream().map(role -> "ROLE_" + role).toList()));
        this.user = user;
        setAuthenticated(true);
    }

    @Override
    public AuthUser getPrincipal() {
        return user;
    }

    @Override
    public Object getCredentials() {
        return null;
    }
}
