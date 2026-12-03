package ch.uhc_yetis.nightmanager.application.gamegeneration;

import ch.uhc_yetis.nightmanager.application.gamegeneration.dto.*;
import ch.uhc_yetis.nightmanager.domain.model.CategoryType;
import ch.uhc_yetis.nightmanager.domain.model.GameType;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Pure schedule computation (no persistence). See GAME_GENERATION.md for the rules.
 */
final class SchedulePlanner {

    static final int GAME_MINUTES = 10;
    static final int GROUP_ROUNDS = 5;
    static final int YETIS_MAIN_ROUNDS = 2;
    static final int YETIS_HALF_ROUNDS = 3;
    static final int MIN_TEAMS_SINGLE = 4;
    static final int MIN_TEAMS_YETIS = 8;

    record CategoryInput(long id, String name, CategoryType type, List<TeamRefDto> teams) {
    }

    private record GameSpec(GameType type, TeamRefDto home, TeamRefDto guest, boolean placeholder) {
    }

    /** Ordered rounds of one category (or Yetis half); index = global round, empty = pause. */
    private static final class Unit {
        private final String categoryRef;
        private final List<List<GameSpec>> rounds;
        private final Unit after;
        private LocalDateTime end;
        private int lastHall = -1;

        private Unit(String categoryRef, List<List<GameSpec>> rounds, Unit after) {
            this.categoryRef = categoryRef;
            this.rounds = rounds;
            this.after = after;
        }
    }

    private record BracketOwner(String categoryRef, String categoryName) {
    }

    private final List<Long> hallIds;
    private final LocalDateTime startTime;
    private final List<ScheduleBreakDto> breaks;
    private final AtomicLong placeholderCounter = new AtomicLong();
    private final ProposalPayload payload = new ProposalPayload();
    private final List<Unit> units = new ArrayList<>();
    private final List<BracketOwner> bracketOwners = new ArrayList<>();

    private SchedulePlanner(List<Long> hallIds, LocalDateTime startTime, List<ScheduleBreakDto> breaks) {
        this.hallIds = hallIds;
        this.startTime = startTime;
        this.breaks = breaks == null ? List.of() : breaks;
    }

    static ProposalPayload plan(List<CategoryInput> categories, List<Long> hallIds, LocalDateTime startTime, List<ScheduleBreakDto> breaks) {
        if (hallIds.isEmpty()) {
            throw new IllegalArgumentException("no halls");
        }
        SchedulePlanner planner = new SchedulePlanner(hallIds, startTime, breaks);
        for (CategoryInput category : categories) {
            planner.addCategory(category);
        }
        planner.schedule();
        return planner.payload;
    }

    static String existingCategoryRef(long categoryId) {
        return "existing-" + categoryId;
    }

    private static String virtualCategoryRef(long parentCategoryId, String suffix) {
        return "virtual-" + parentCategoryId + "-" + suffix;
    }

    // ── Rounds per category ─────────────────────────────────────────────────

    private void addCategory(CategoryInput category) {
        String categoryRef = existingCategoryRef(category.id());
        ProposedCategoryDto existing = new ProposedCategoryDto();
        existing.setRef(categoryRef);
        existing.setName(category.name());
        existing.setType(category.type());
        existing.setExistingCategoryId(category.id());
        payload.getCategories().add(existing);

        List<TeamRefDto> teams = category.teams();
        if (category.type() == CategoryType.YETIS_CUP) {
            Unit main = new Unit(categoryRef, realRounds(teams, YETIS_MAIN_ROUNDS), null);
            units.add(main);

            int winnerCount = teams.size() / 2;
            int loserCount = teams.size() - winnerCount;
            addYetisHalf(category, main, "winner", " Winner", winnerCount);
            addYetisHalf(category, main, "loser", " Loser", loserCount);
        } else {
            units.add(new Unit(categoryRef, realRounds(teams, GROUP_ROUNDS), null));
            bracketOwners.add(new BracketOwner(categoryRef, category.name()));
        }
    }

    private void addYetisHalf(CategoryInput parent, Unit main, String suffix, String nameSuffix, int teamCount) {
        String ref = virtualCategoryRef(parent.id(), suffix);
        String name = parent.name() + nameSuffix;

        ProposedCategoryDto half = new ProposedCategoryDto();
        half.setRef(ref);
        half.setName(name);
        half.setType(CategoryType.SINGLE_CATEGORY);
        half.setParentCategoryId(parent.id());
        payload.getCategories().add(half);

        List<TeamRefDto> seeds = new ArrayList<>();
        for (int i = 0; i < teamCount; i++) {
            seeds.add(placeholderTeamRef(ref, name + " Setzung " + (i + 1)));
        }
        List<List<GameSpec>> rounds = new ArrayList<>();
        for (int i = 0; i < main.rounds.size(); i++) {
            rounds.add(List.of());
        }
        rounds.addAll(toSpecs(seeds, RoundRobinScheduler.partialRoundRobinRounds(teamCount, YETIS_HALF_ROUNDS), true));
        units.add(new Unit(ref, rounds, main));
        bracketOwners.add(new BracketOwner(ref, name));
    }

    private List<List<GameSpec>> realRounds(List<TeamRefDto> teams, int maxRounds) {
        int fullRounds = teams.size() % 2 == 0 ? teams.size() - 1 : teams.size();
        return toSpecs(teams, RoundRobinScheduler.partialRoundRobinRounds(teams.size(), Math.min(maxRounds, fullRounds)), false);
    }

    private List<List<GameSpec>> toSpecs(List<TeamRefDto> teams, List<List<int[]>> rounds, boolean placeholder) {
        List<List<GameSpec>> result = new ArrayList<>();
        for (List<int[]> round : rounds) {
            List<GameSpec> specs = new ArrayList<>();
            for (int[] pair : round) {
                specs.add(new GameSpec(GameType.GROUP_STAGE, teams.get(pair[0]), teams.get(pair[1]), placeholder));
            }
            result.add(specs);
        }
        return result;
    }

    // ── Timing ──────────────────────────────────────────────────────────────

    private void schedule() {
        LocalDateTime[] hallCursor = new LocalDateTime[hallIds.size()];
        Arrays.fill(hallCursor, startTime);
        int maxRounds = units.stream().mapToInt(u -> u.rounds.size()).max().orElse(0);
        LocalDateTime floor = startTime;
        LocalDateTime latestEnd = startTime;

        for (int round = 0; round < maxRounds; round++) {
            int position = 0;
            for (Unit unit : units) {
                if (round >= unit.rounds.size() || unit.rounds.get(round).isEmpty()) {
                    continue;
                }
                int hall = chooseHall(unit, position++ + round);
                LocalDateTime cursor = max(hallCursor[hall], floor);
                if (unit.end != null) {
                    cursor = max(cursor, unit.end);
                }
                if (unit.after != null && unit.after.end != null) {
                    cursor = max(cursor, unit.after.end);
                }
                for (GameSpec spec : unit.rounds.get(round)) {
                    payload.getGames().add(buildGame(unit.categoryRef, hallIds.get(hall), cursor, spec));
                    cursor = cursor.plusMinutes(GAME_MINUTES);
                }
                hallCursor[hall] = cursor;
                unit.end = cursor;
                unit.lastHall = hall;
                latestEnd = max(latestEnd, cursor);
            }
            boolean lastRound = round == maxRounds - 1;
            if (!lastRound) {
                floor = max(floor, latestEnd.plusMinutes(breakAfterRound(round + 1)));
            }
        }

        LocalDateTime knockoutStart = latestEnd.plusMinutes(breakAfterRound(maxRounds) + breakAfterStage(GameType.GROUP_STAGE));
        LocalDateTime semiEnd = placeBrackets(knockoutStart, GameType.SEMI_FINAL);
        placeBrackets(semiEnd.plusMinutes(breakAfterStage(GameType.SEMI_FINAL)), GameType.FINAL);
    }

    /** Alternating hall by position, but never the hall this category just played in. */
    private int chooseHall(Unit unit, int preferred) {
        int hall = preferred % hallIds.size();
        if (hallIds.size() > 1 && hall == unit.lastHall) {
            hall = (hall + 1) % hallIds.size();
        }
        return hall;
    }

    private int breakAfterRound(int round) {
        return breaks.stream()
                .filter(b -> b.getAfterRound() != null && b.getAfterRound() == round)
                .mapToInt(ScheduleBreakDto::getMinutes).sum();
    }

    private int breakAfterStage(GameType stage) {
        return breaks.stream()
                .filter(b -> b.getAfterRound() == null && b.getAfterStage() == stage)
                .mapToInt(ScheduleBreakDto::getMinutes).sum();
    }

    // ── Knockout ────────────────────────────────────────────────────────────

    /**
     * Places the two games of every bracket owner side by side (lower hall id first)
     * so downstream generators, which tell 1v4/2v3 and big/small final apart by
     * hall id, keep working. With a single hall the games run one after another.
     */
    private LocalDateTime placeBrackets(LocalDateTime start, GameType stage) {
        List<GameSpec[]> pairs = new ArrayList<>();
        for (BracketOwner owner : bracketOwners) {
            pairs.add(bracketSpecs(owner, stage));
        }
        List<String> refs = bracketOwners.stream().map(BracketOwner::categoryRef).toList();

        if (hallIds.size() == 1) {
            LocalDateTime cursor = start;
            for (int i = 0; i < pairs.size(); i++) {
                for (GameSpec spec : pairs.get(i)) {
                    payload.getGames().add(buildGame(refs.get(i), hallIds.get(0), cursor, spec));
                    cursor = cursor.plusMinutes(GAME_MINUTES);
                }
            }
            return cursor;
        }

        int pairsPerSlot = hallIds.size() / 2;
        for (int i = 0; i < pairs.size(); i++) {
            LocalDateTime time = start.plusMinutes((long) (i / pairsPerSlot) * GAME_MINUTES);
            int hall = (i % pairsPerSlot) * 2;
            payload.getGames().add(buildGame(refs.get(i), hallIds.get(hall), time, pairs.get(i)[0]));
            payload.getGames().add(buildGame(refs.get(i), hallIds.get(hall + 1), time, pairs.get(i)[1]));
        }
        int slots = (pairs.size() + pairsPerSlot - 1) / pairsPerSlot;
        return start.plusMinutes((long) slots * GAME_MINUTES);
    }

    private GameSpec[] bracketSpecs(BracketOwner owner, GameType stage) {
        String ref = owner.categoryRef();
        String name = owner.categoryName();
        if (stage == GameType.SEMI_FINAL) {
            return new GameSpec[]{
                    new GameSpec(GameType.SEMI_FINAL, placeholderTeamRef(ref, name + " (1.)"), placeholderTeamRef(ref, name + " (4.)"), true),
                    new GameSpec(GameType.SEMI_FINAL, placeholderTeamRef(ref, name + " (2.)"), placeholderTeamRef(ref, name + " (3.)"), true)
            };
        }
        return new GameSpec[]{
                new GameSpec(GameType.FINAL, placeholderTeamRef(ref, "Sieger HF1 " + name), placeholderTeamRef(ref, "Sieger HF2 " + name), true),
                new GameSpec(GameType.FINAL, placeholderTeamRef(ref, "Verlierer HF1 " + name), placeholderTeamRef(ref, "Verlierer HF2 " + name), true)
        };
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private ProposedGameDto buildGame(String categoryRef, long hallId, LocalDateTime startDate, GameSpec spec) {
        ProposedGameDto game = new ProposedGameDto();
        game.setTempId(UUID.randomUUID().toString());
        game.setCategoryRef(categoryRef);
        game.setHallId(hallId);
        game.setStartDate(startDate);
        game.setType(spec.type());
        game.setTeamHome(spec.home());
        game.setTeamGuest(spec.guest());
        game.setPlaceholder(spec.placeholder());
        return game;
    }

    private TeamRefDto placeholderTeamRef(String categoryRef, String name) {
        TeamRefDto ref = new TeamRefDto();
        ref.setRef("ph-" + placeholderCounter.incrementAndGet());
        ref.setName(name);
        ref.setCategoryRef(categoryRef);
        return ref;
    }

    private static LocalDateTime max(LocalDateTime a, LocalDateTime b) {
        return a.isAfter(b) ? a : b;
    }
}
