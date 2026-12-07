package ch.uhc_yetis.nightmanager.application.gamegeneration;

import ch.uhc_yetis.nightmanager.application.CustomException;
import ch.uhc_yetis.nightmanager.application.Status;
import ch.uhc_yetis.nightmanager.application.gamegeneration.dto.*;
import ch.uhc_yetis.nightmanager.domain.model.*;
import ch.uhc_yetis.nightmanager.domain.repository.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Builds and persists editable "game generation proposals": a full,
 * hall-by-hall schedule of group-stage and placeholder knockout games for a
 * selection of categories, computed up front (before any results exist) so it
 * can be reviewed, adjusted and only then committed into real Game/Team rows.
 */
@Service
public class GameGenerationService {

    private static final long GAME_DURATION_MILLIS = 10 * 60 * 1000L;

    private final GameGenerationProposalRepository proposalRepository;
    private final CategoryRepository categoryRepository;
    private final TeamRepository teamRepository;
    private final GameRepository gameRepository;
    private final HallRepository hallRepository;
    private final TournamentRepository tournamentRepository;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    public GameGenerationService(GameGenerationProposalRepository proposalRepository,
                                  CategoryRepository categoryRepository,
                                  TeamRepository teamRepository,
                                  GameRepository gameRepository,
                                  HallRepository hallRepository,
                                  TournamentRepository tournamentRepository) {
        this.proposalRepository = proposalRepository;
        this.categoryRepository = categoryRepository;
        this.teamRepository = teamRepository;
        this.gameRepository = gameRepository;
        this.hallRepository = hallRepository;
        this.tournamentRepository = tournamentRepository;
    }

    public List<Category> getEligibleCategories(long tournamentId) {
        Tournament tournament = findTournament(tournamentId);
        return this.categoryRepository.findByTournament(tournament).stream()
                .filter(category -> category.getParentCategory() == null)
                .filter(category -> category.getState() != CategoryState.DISABLED)
                .filter(category -> category.getType() != CategoryType.DOUBLE_CATEGORIES)
                .filter(category -> this.gameRepository.findByCategory(category).isEmpty())
                .collect(Collectors.toList());
    }

    public List<ProposalSummaryDto> listProposals(long tournamentId) {
        Tournament tournament = findTournament(tournamentId);
        return this.proposalRepository.findByTournamentOrderByCreatedAtDesc(tournament).stream()
                .map(this::toSummaryDto)
                .collect(Collectors.toList());
    }

    public GameGenerationProposalDto getProposal(long id) {
        GameGenerationProposal entity = findProposal(id);
        return toDto(entity, readPayload(entity));
    }

    public GameGenerationProposalDto propose(long tournamentId, ProposeRequest request) {
        Tournament tournament = findTournament(tournamentId);
        List<Hall> halls = this.hallRepository.findAll().stream()
                .sorted(Comparator.comparingLong(Hall::getId))
                .collect(Collectors.toList());
        if (halls.isEmpty()) {
            throw new CustomException("Keine Hallen vorhanden", Status.NOT_FOUND);
        }
        if (request.getCategoryIds() == null || request.getCategoryIds().isEmpty()) {
            throw new CustomException("Keine Kategorien ausgewählt", Status.NOT_FOUND);
        }
        List<Category> categories = request.getCategoryIds().stream()
                .map(id -> this.categoryRepository.findById(id)
                        .orElseThrow(() -> new CustomException("Kategorie mit id " + id + " nicht gefunden", Status.NOT_FOUND)))
                .collect(Collectors.toList());
        LocalDateTime startTime = request.getStartTime() != null ? request.getStartTime() : LocalDateTime.now();

        ProposalPayload payload = buildPayload(categories, halls, startTime, request.getBreaks());

        GameGenerationProposal entity = new GameGenerationProposal();
        entity.setTournament(tournament);
        entity.setName(request.getName() != null && !request.getName().isBlank()
                ? request.getName()
                : "Spielplan-Entwurf " + startTime.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")));
        entity.setStartTime(startTime);
        entity.setStatus(ProposalStatus.DRAFT);
        entity.setPayload(writePayload(payload));
        GameGenerationProposal saved = this.proposalRepository.save(entity);
        return toDto(saved, payload);
    }

    public GameGenerationProposalDto updateProposal(long id, GameGenerationProposalDto dto) {
        GameGenerationProposal entity = findProposal(id);
        if (entity.getStatus() == ProposalStatus.COMMITTED) {
            throw new CustomException("Vorschlag wurde bereits umgesetzt und kann nicht mehr bearbeitet werden", Status.ALREADY_EXISTS);
        }
        if (dto.getName() != null && !dto.getName().isBlank()) {
            entity.setName(dto.getName());
        }
        if (dto.getStartTime() != null) {
            entity.setStartTime(dto.getStartTime());
        }
        ProposalPayload payload = new ProposalPayload();
        payload.setCategories(dto.getCategories() != null ? dto.getCategories() : new ArrayList<>());
        payload.setGames(dto.getGames() != null ? dto.getGames() : new ArrayList<>());
        entity.setPayload(writePayload(payload));
        entity.setUpdatedAt(Instant.now());
        GameGenerationProposal saved = this.proposalRepository.save(entity);
        return toDto(saved, payload);
    }

    public void deleteProposal(long id) {
        GameGenerationProposal entity = findProposal(id);
        this.proposalRepository.delete(entity);
    }

    @Transactional
    public List<Category> commit(long id) {
        GameGenerationProposal entity = findProposal(id);
        if (entity.getStatus() == ProposalStatus.COMMITTED) {
            throw new CustomException("Vorschlag wurde bereits umgesetzt", Status.ALREADY_EXISTS);
        }
        ProposalPayload payload = readPayload(entity);

        Map<String, Long> categoryIdByRef = new HashMap<>();
        for (ProposedCategoryDto category : payload.getCategories()) {
            if (category.getExistingCategoryId() != null) {
                categoryIdByRef.put(category.getRef(), category.getExistingCategoryId());
                if (category.getType() == CategoryType.YETIS_CUP) {
                    // YetisCupGeneratorFactory only offers the split generator in this state
                    Category yetisCup = this.categoryRepository.findById(category.getExistingCategoryId())
                            .orElseThrow(() -> new CustomException("Kategorie nicht gefunden", Status.NOT_FOUND));
                    yetisCup.setState(CategoryState.CROKI_FIRST);
                    this.categoryRepository.save(yetisCup);
                }
            }
        }
        for (ProposedCategoryDto category : payload.getCategories()) {
            if (category.getExistingCategoryId() == null) {
                Category parent = category.getParentCategoryId() != null
                        ? this.categoryRepository.findById(category.getParentCategoryId())
                            .orElseThrow(() -> new CustomException("Übergeordnete Kategorie nicht gefunden", Status.NOT_FOUND))
                        : null;
                Category created = new Category();
                created.setName(category.getName());
                created.setType(category.getType());
                created.setState(CategoryState.SEMI_FINAL);
                created.setTournament(entity.getTournament());
                created.setParentCategory(parent);
                created.setShowOnDisplay(true);
                Category saved = this.categoryRepository.save(created);
                categoryIdByRef.put(category.getRef(), saved.getId());
            }
        }

        List<Hall> halls = this.hallRepository.findAll();
        if (halls.isEmpty()) {
            throw new CustomException("Keine Hallen vorhanden", Status.NOT_FOUND);
        }

        Map<String, Long> teamIdByRef = new HashMap<>();
        for (ProposedGameDto game : payload.getGames()) {
            if (game.isPause()) continue;
            resolveTeam(game.getTeamHome(), teamIdByRef, categoryIdByRef);
            resolveTeam(game.getTeamGuest(), teamIdByRef, categoryIdByRef);
        }

        for (ProposedGameDto proposedGame : payload.getGames()) {
            if (proposedGame.isPause()) {
                commitPause(proposedGame, halls, entity.getTournament());
                continue;
            }
            Long categoryId = categoryIdByRef.get(proposedGame.getCategoryRef());
            if (categoryId == null) {
                throw new CustomException("Kategorie-Referenz '" + proposedGame.getCategoryRef() + "' konnte nicht aufgelöst werden", Status.NOT_FOUND);
            }
            Game game = new Game();
            game.setCategory(this.categoryRepository.findById(categoryId)
                    .orElseThrow(() -> new CustomException("Kategorie nicht gefunden", Status.NOT_FOUND)));
            game.setHall(this.hallRepository.findById(proposedGame.getHallId())
                    .orElseThrow(() -> new CustomException("Halle nicht gefunden", Status.NOT_FOUND)));
            game.setStartDate(proposedGame.getStartDate());
            game.setDuration(GAME_DURATION_MILLIS);
            game.setType(proposedGame.getType());
            game.setState(GameState.OPEN);
            game.setPlaceholder(proposedGame.isPlaceholder());
            game.setTeamHome(this.teamRepository.findById(teamIdByRef.get(proposedGame.getTeamHome().getRef()))
                    .orElseThrow(() -> new CustomException("Team nicht gefunden", Status.NOT_FOUND)));
            game.setTeamGuest(this.teamRepository.findById(teamIdByRef.get(proposedGame.getTeamGuest().getRef()))
                    .orElseThrow(() -> new CustomException("Team nicht gefunden", Status.NOT_FOUND)));
            this.gameRepository.save(game);
        }

        entity.setStatus(ProposalStatus.COMMITTED);
        entity.setUpdatedAt(Instant.now());
        this.proposalRepository.save(entity);

        return payload.getCategories().stream()
                .map(category -> this.categoryRepository.findById(categoryIdByRef.get(category.getRef()))
                        .orElseThrow(() -> new CustomException("Kategorie nicht gefunden", Status.NOT_FOUND)))
                .collect(Collectors.toList());
    }

    private void commitPause(ProposedGameDto pause, List<Hall> halls, Tournament tournament) {
        String label = pause.getPauseLabel() == null || pause.getPauseLabel().isBlank()
                ? "Rangverkündigung Inpuls"
                : pause.getPauseLabel().trim();
        int minutes = pause.getPauseMinutes() != null ? pause.getPauseMinutes() : 10;
        for (Hall hall : halls) {
            Game game = new Game();
            game.setHall(hall);
            game.setTournament(tournament);
            game.setStartDate(pause.getStartDate());
            game.setDuration(minutes * 60 * 1000L);
            game.setType(GameType.GROUP_STAGE);
            game.setState(GameState.OPEN);
            game.setPlaceholder(true);
            game.setPause(true);
            game.setPauseLabel(label);
            this.gameRepository.save(game);
        }
    }

    private void resolveTeam(TeamRefDto ref, Map<String, Long> teamIdByRef, Map<String, Long> categoryIdByRef) {
        if (teamIdByRef.containsKey(ref.getRef())) {
            return;
        }
        if (ref.getExistingTeamId() != null) {
            teamIdByRef.put(ref.getRef(), ref.getExistingTeamId());
            return;
        }
        Long categoryId = categoryIdByRef.get(ref.getCategoryRef());
        if (categoryId == null) {
            throw new CustomException("Kategorie-Referenz '" + ref.getCategoryRef() + "' für Platzhalter-Team konnte nicht aufgelöst werden", Status.NOT_FOUND);
        }
        Team team = new Team();
        team.setName(ref.getName());
        team.setPlaceholder(true);
        team.setRank(0);
        team.setCategory(this.categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CustomException("Kategorie nicht gefunden", Status.NOT_FOUND)));
        Team saved = this.teamRepository.save(team);
        teamIdByRef.put(ref.getRef(), saved.getId());
    }

    // ── Proposal building ───────────────────────────────────────────────────

    private ProposalPayload buildPayload(List<Category> categories, List<Hall> halls, LocalDateTime startTime, List<ScheduleBreakDto> breaks) {
        List<SchedulePlanner.CategoryInput> inputs = new ArrayList<>();
        for (Category category : categories) {
            int minTeams;
            if (category.getType() == CategoryType.YETIS_CUP) {
                minTeams = SchedulePlanner.MIN_TEAMS_YETIS;
            } else if (category.getType() == CategoryType.SINGLE_CATEGORY) {
                minTeams = SchedulePlanner.MIN_TEAMS_SINGLE;
            } else {
                throw new CustomException("Kategorie '" + category.getName() + "' (" + category.getType() + ") wird nicht unterstützt", Status.NOT_FOUND);
            }
            List<TeamRefDto> teams = this.teamRepository.findByCategoryAndPlaceholderIsFalse(category).stream()
                    .map(this::existingTeamRef)
                    .collect(Collectors.toList());
            if (teams.size() < minTeams) {
                throw new CustomException("Kategorie '" + category.getName() + "' braucht mindestens " + minTeams + " Teams", Status.NOT_FOUND);
            }
            inputs.add(new SchedulePlanner.CategoryInput(category.getId(), category.getName(), category.getType(), teams));
        }
        List<Long> hallIds = halls.stream().map(Hall::getId).collect(Collectors.toList());
        return SchedulePlanner.plan(inputs, hallIds, startTime, breaks);
    }

    private TeamRefDto existingTeamRef(Team team) {
        TeamRefDto ref = new TeamRefDto();
        ref.setRef("team-" + team.getId());
        ref.setName(team.getName());
        ref.setExistingTeamId(team.getId());
        return ref;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private Tournament findTournament(long tournamentId) {
        return this.tournamentRepository.findById(tournamentId)
                .orElseThrow(() -> new CustomException("Turnier mit id " + tournamentId + " nicht gefunden", Status.NOT_FOUND));
    }

    private GameGenerationProposal findProposal(long id) {
        return this.proposalRepository.findById(id)
                .orElseThrow(() -> new CustomException("Vorschlag mit id " + id + " nicht gefunden", Status.NOT_FOUND));
    }

    private ProposalPayload readPayload(GameGenerationProposal entity) {
        try {
            return this.objectMapper.readValue(entity.getPayload(), ProposalPayload.class);
        } catch (JsonProcessingException e) {
            e.printStackTrace();
            throw new CustomException("Vorschlag konnte nicht gelesen werden", Status.NOT_FOUND);
        }
    }

    private String writePayload(ProposalPayload payload) {
        try {
            return this.objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new CustomException("Vorschlag konnte nicht gespeichert werden", Status.NOT_FOUND);
        }
    }

    private GameGenerationProposalDto toDto(GameGenerationProposal entity, ProposalPayload payload) {
        GameGenerationProposalDto dto = new GameGenerationProposalDto();
        dto.setId(entity.getId());
        dto.setTournamentId(entity.getTournament().getId());
        dto.setName(entity.getName());
        dto.setStartTime(entity.getStartTime());
        dto.setStatus(entity.getStatus());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
        dto.setCategories(payload.getCategories());
        dto.setGames(payload.getGames());
        return dto;
    }

    private ProposalSummaryDto toSummaryDto(GameGenerationProposal entity) {
        ProposalPayload payload = readPayload(entity);
        ProposalSummaryDto dto = new ProposalSummaryDto();
        dto.setId(entity.getId());
        dto.setName(entity.getName());
        dto.setStartTime(entity.getStartTime());
        dto.setStatus(entity.getStatus());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
        dto.setGameCount(payload.getGames().size());
        return dto;
    }
}
