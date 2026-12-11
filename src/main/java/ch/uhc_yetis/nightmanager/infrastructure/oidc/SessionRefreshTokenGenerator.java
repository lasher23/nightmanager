package ch.uhc_yetis.nightmanager.infrastructure.oidc;

import ch.uhc_yetis.nightmanager.domain.repository.OtpUserRepository;
import ch.uhc_yetis.nightmanager.infrastructure.auth.otp.OtpCodeAuthenticationToken;
import org.springframework.security.crypto.keygen.Base64StringKeyGenerator;
import org.springframework.security.crypto.keygen.StringKeyGenerator;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;

import java.time.Instant;
import java.util.Base64;

/** Generates rotating refresh tokens, capped at the original OTP user's validity. */
public class SessionRefreshTokenGenerator implements OAuth2TokenGenerator<OAuth2RefreshToken> {

    private final StringKeyGenerator tokenGenerator = new Base64StringKeyGenerator(
            Base64.getUrlEncoder().withoutPadding(), 96);
    private final OtpUserRepository otpUserRepository;

    public SessionRefreshTokenGenerator(OtpUserRepository otpUserRepository) {
        this.otpUserRepository = otpUserRepository;
    }

    @Override
    public OAuth2RefreshToken generate(OAuth2TokenContext context) {
        if (!OAuth2TokenType.REFRESH_TOKEN.equals(context.getTokenType())) {
            return null;
        }

        Instant issuedAt = Instant.now();
        Instant configuredExpiresAt = issuedAt.plus(
                context.getRegisteredClient().getTokenSettings().getRefreshTokenTimeToLive());
        Instant expiresAt = configuredExpiresAt;

        if (context.getPrincipal() instanceof OtpCodeAuthenticationToken otpAuthentication) {
            String otpCode = (String) otpAuthentication.getCredentials();
            expiresAt = otpUserRepository.findByToken(otpCode)
                    .map(otpUser -> configuredExpiresAt.isAfter(otpUser.getValidUntil())
                            ? otpUser.getValidUntil()
                            : configuredExpiresAt)
                    .orElse(issuedAt);
        }

        if (!expiresAt.isAfter(issuedAt)) {
            return null;
        }

        return new OAuth2RefreshToken(tokenGenerator.generateKey(), issuedAt, expiresAt);
    }
}
