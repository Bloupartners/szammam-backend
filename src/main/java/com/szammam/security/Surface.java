package com.szammam.security;

import com.szammam.identity.domain.ClientType;

/**
 * The four API surfaces. Each one issues access tokens with its own audience and accepts only those, and its
 * sessions are stored with the matching {@link ClientType}.
 */
public enum Surface {
    PARTNERS("partners", "/api/partners/v1", ClientType.PARTNERS),
    MOBILE("mobile", "/api/mobile/v1", ClientType.MOBILE),
    LANDING("landing", "/api/landing/v1", ClientType.LANDING),
    ADMIN("admin", "/api/admin/v1", ClientType.ADMIN);

    private final String audience;
    private final String basePath;
    private final ClientType clientType;

    Surface(String audience, String basePath, ClientType clientType) {
        this.audience = audience;
        this.basePath = basePath;
        this.clientType = clientType;
    }

    public String audience() {
        return audience;
    }

    public String basePath() {
        return basePath;
    }

    public ClientType clientType() {
        return clientType;
    }
}
