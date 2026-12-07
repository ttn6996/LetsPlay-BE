package com.letsplay.auth;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GoogleIdentityVerifierTest {

    @Test
    void mergesPrimaryAndAllowedGoogleClientIds() {
        String mobileWebClientId = "1098712878681-0uon5esrnq3jne11vcqaeebcmsbhervp.apps.googleusercontent.com";
        String legacyWebClientId = "982471785946-qa46gmvmhqmb68ue78a4obsusm10t1at.apps.googleusercontent.com";

        GoogleIdentityVerifier verifier = new GoogleIdentityVerifier(
                mobileWebClientId,
                mobileWebClientId + ", " + legacyWebClientId
        );

        assertThat(verifier.getAllowedAudiences())
                .containsExactly(mobileWebClientId, legacyWebClientId);
    }
}
