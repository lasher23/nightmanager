package ch.uhc_yetis.nightmanager.application;

import ch.uhc_yetis.nightmanager.application.mail.UserMailSender;
import ch.uhc_yetis.nightmanager.domain.model.*;
import ch.uhc_yetis.nightmanager.domain.repository.ApplicationUserRepository;
import ch.uhc_yetis.nightmanager.domain.repository.CategoryRepository;
import ch.uhc_yetis.nightmanager.domain.repository.GameRepository;
import ch.uhc_yetis.nightmanager.domain.repository.RegistrationRequestRepository;
import ch.uhc_yetis.nightmanager.domain.repository.TeamRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Sends each team of a category its personal "Spielplan" (only the games the team plays) by e-mail.
 * Teams carry no e-mail themselves; the address is taken from the registration request with the same team name.
 */
@Service
public class ScheduleMailService {

    private static final Logger log = LoggerFactory.getLogger(ScheduleMailService.class);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    public record TeamScheduleInfo(long teamId, String teamName, String email, int gameCount) {}

    public record SendFailure(String teamName, String reason) {}

    public record SendResult(List<String> sent, List<SendFailure> failed) {}

    private final CategoryRepository categoryRepository;
    private final TeamRepository teamRepository;
    private final GameRepository gameRepository;
    private final RegistrationRequestRepository requestRepository;
    private final ApplicationUserRepository applicationUserRepository;
    private final UserMailSender userMailSender;

    public ScheduleMailService(CategoryRepository categoryRepository, TeamRepository teamRepository,
                               GameRepository gameRepository, RegistrationRequestRepository requestRepository,
                               ApplicationUserRepository applicationUserRepository, UserMailSender userMailSender) {
        this.categoryRepository = categoryRepository;
        this.teamRepository = teamRepository;
        this.gameRepository = gameRepository;
        this.requestRepository = requestRepository;
        this.applicationUserRepository = applicationUserRepository;
        this.userMailSender = userMailSender;
    }

    public List<TeamScheduleInfo> preview(Long categoryId) {
        Category category = findCategory(categoryId);
        Map<String, String> emails = emailsByTeamName(category);
        List<TeamScheduleInfo> result = new ArrayList<>();
        for (Team team : teamRepository.findByCategoryAndPlaceholderIsFalse(category)) {
            int games = gameRepository.findAllByTeamAndCategoryOrderByStartDate(team, category).size();
            result.add(new TeamScheduleInfo(team.getId(), team.getName(), emails.get(key(team.getName())), games));
        }
        result.sort(Comparator.comparing(TeamScheduleInfo::teamName, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    /** Sends to all teams of the category, or only to {@code teamId} if given. */
    public SendResult send(Long categoryId, Long teamId, String baseUrl, String overrideEmail, String actingUserEmail) {
        Category category = findCategory(categoryId);
        ApplicationUser actingUser = applicationUserRepository.findByEmail(actingUserEmail);
        if (actingUser == null || actingUser.getMicrosoftPrincipalName() == null) {
            throw new CustomException(
                    "Kein Microsoft-Konto verknüpft — bitte einmal über Microsoft anmelden, um E-Mails versenden zu können.",
                    Status.MAIL_FAILED);
        }
        String override = overrideEmail == null || overrideEmail.isBlank() ? null : overrideEmail.trim();
        if (override != null) {
            if (teamId == null) {
                throw new CustomException("Eine abweichende E-Mail-Adresse ist nur für ein einzelnes Team möglich", Status.ALREADY_EXISTS);
            }
            if (!override.matches("[^\\s@,;]+@[^\\s@,;]+\\.[^\\s@,;]+")) {
                throw new CustomException("Ungültige E-Mail-Adresse", Status.ALREADY_EXISTS);
            }
        }
        String base = normalizeBaseUrl(baseUrl);
        Map<String, String> emails = emailsByTeamName(category);

        List<Team> teams = teamRepository.findByCategoryAndPlaceholderIsFalse(category);
        if (teamId != null) {
            teams = teams.stream().filter(t -> t.getId() == teamId).toList();
            if (teams.isEmpty()) {
                throw new CustomException("Team nicht in dieser Kategorie gefunden", Status.NOT_FOUND);
            }
        }

        List<String> sent = new ArrayList<>();
        List<SendFailure> failed = new ArrayList<>();
        for (Team team : teams) {
            String email = override != null ? override : emails.get(key(team.getName()));
            if (email == null || email.isBlank()) {
                failed.add(new SendFailure(team.getName(), "Keine E-Mail-Adresse gefunden"));
                continue;
            }
            List<Game> games = gameRepository.findAllByTeamAndCategoryOrderByStartDate(team, category);
            if (games.isEmpty()) {
                failed.add(new SendFailure(team.getName(), "Keine Spiele vorhanden"));
                continue;
            }
            try {
                userMailSender.sendMailAsUser(actingUser.getMicrosoftPrincipalName(),
                        "Spielplan – " + team.getName() + " (" + category.getName() + ")",
                        buildHtml(team, category, games, base), email);
                sent.add(team.getName());
            } catch (Exception e) {
                log.error("Failed to send schedule to team {}", team.getId(), e);
                failed.add(new SendFailure(team.getName(), e.getMessage()));
            }
        }
        return new SendResult(sent, failed);
    }

    private Map<String, String> emailsByTeamName(Category category) {
        Map<String, String> map = new HashMap<>();
        if (category.getTournament() == null) return map;
        List<RegistrationRequest> requests = requestRepository.findByRegistrationGroup_Tournament_Id(category.getTournament().getId());
        // approved requests win over others with the same team name
        requests.sort(Comparator.comparing((RegistrationRequest r) -> r.getStatus() == RegistrationRequestStatus.APPROVED ? 1 : 0));
        for (RegistrationRequest r : requests) {
            map.put(key(r.getTeamName()), r.getContactEmail());
        }
        return map;
    }

    private static String key(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeBaseUrl(String baseUrl) {
        if (baseUrl == null || !baseUrl.matches("https?://[^\\s/]+(:\\d+)?/?")) {
            throw new CustomException("Ungültige Basis-URL", Status.ALREADY_EXISTS);
        }
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    private Category findCategory(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new CustomException("Kategorie mit id " + id + " nicht gefunden", Status.NOT_FOUND));
    }

    private String buildHtml(Team team, Category category, List<Game> games, String base) {
        String gamesUrl = base + "/v2/public/games?categoryId=" + category.getId() + "&teamId=" + team.getId();
        String allGamesUrl = base + "/v2/public/games?categoryId=" + category.getId();
        String rankingUrl = base + "/v2/public/categories/" + category.getId() + "/ranking";

        StringBuilder rows = new StringBuilder();
        for (Game g : games) {
            boolean home = g.getTeamHome() != null && g.getTeamHome().getId() == team.getId();
            Team opponent = home ? g.getTeamGuest() : g.getTeamHome();
            String when = g.getStartDate() != null ? g.getStartDate().format(DATE_TIME) : "–";
            String hall = g.getHall() != null ? g.getHall().getName() : "–";
            String type = switch (g.getType()) {
                case GROUP_STAGE -> "Gruppenphase";
                case SEMI_FINAL -> "Halbfinal";
                case FINAL -> "Final";
            };
            rows.append("<tr>")
                    .append(cell(when)).append(cell(hall))
                    .append(cell(opponent != null ? opponent.getName() : "–"))
                    .append(cell(type))
                    .append("</tr>");
        }

        return """
                <div style="font-family:'Segoe UI',Arial,sans-serif;font-size:14px;color:#222;">
                  <p>Hallo %s</p>
                  <p>Hier ist der Spielplan für <strong>%s</strong> in der Kategorie <strong>%s</strong>:</p>
                  <table style="border-collapse:collapse;margin:12px 0;">
                    <tr style="background:#f2f2f7;text-align:left;">
                      <th style="padding:6px 10px;border:1px solid #ddd;">Zeit</th>
                      <th style="padding:6px 10px;border:1px solid #ddd;">Halle</th>
                      <th style="padding:6px 10px;border:1px solid #ddd;">Gegner</th>
                      <th style="padding:6px 10px;border:1px solid #ddd;">Phase</th>
                    </tr>
                    %s
                  </table>
                  <p>Aktuelle Spiele und Resultate online:</p>
                  <ul>
                    <li><a href="%s">Spiele von %s</a></li>
                    <li><a href="%s">Alle Spiele der Kategorie</a></li>
                    <li><a href="%s">Rangliste</a></li>
                  </ul>
                  <p style="color:#888;font-size:12px;">Änderungen am Spielplan sind vorbehalten – bitte prüfe die Links für den aktuellen Stand.</p>
                </div>
                """.formatted(esc(team.getName()), esc(team.getName()), esc(category.getName()), rows,
                gamesUrl, esc(team.getName()), allGamesUrl, rankingUrl);
    }

    private static String cell(String v) {
        return "<td style=\"padding:6px 10px;border:1px solid #ddd;\">" + esc(v) + "</td>";
    }

    private static String esc(String s) {
        return HtmlUtils.htmlEscape(s == null ? "" : s);
    }
}
