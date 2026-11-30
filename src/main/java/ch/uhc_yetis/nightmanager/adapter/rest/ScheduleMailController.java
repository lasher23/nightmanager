package ch.uhc_yetis.nightmanager.adapter.rest;

import ch.uhc_yetis.nightmanager.application.ScheduleMailService;
import ch.uhc_yetis.nightmanager.infrastructure.RoleConstants;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("api/schedule-mails")
public class ScheduleMailController {

    public record SendRequest(Long categoryId, Long teamId, String baseUrl, String email) {}

    private final ScheduleMailService scheduleMailService;

    public ScheduleMailController(ScheduleMailService scheduleMailService) {
        this.scheduleMailService = scheduleMailService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + RoleConstants.REGISTRATION_REQUEST_APPROVE + "')")
    public List<ScheduleMailService.TeamScheduleInfo> preview(@RequestParam Long categoryId) {
        return scheduleMailService.preview(categoryId);
    }

    @PostMapping("/send")
    @PreAuthorize("hasAuthority('" + RoleConstants.REGISTRATION_REQUEST_APPROVE + "')")
    public ScheduleMailService.SendResult send(@RequestBody SendRequest request, Authentication authentication) {
        return scheduleMailService.send(request.categoryId(), request.teamId(), request.baseUrl(), request.email(), extractEmail(authentication));
    }

    private String extractEmail(Authentication authentication) {
        if (authentication.getPrincipal() instanceof OidcUser oidcUser) {
            return oidcUser.getEmail();
        }
        if (authentication.getPrincipal() instanceof Jwt jwt) {
            String email = jwt.getClaimAsString("email");
            if (email != null && !email.isBlank()) return email;
            String upn = jwt.getClaimAsString("preferred_username");
            if (upn != null && !upn.isBlank()) return upn;
        }
        return authentication.getName();
    }
}
