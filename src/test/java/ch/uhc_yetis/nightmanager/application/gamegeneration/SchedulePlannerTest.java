package ch.uhc_yetis.nightmanager.application.gamegeneration;

import ch.uhc_yetis.nightmanager.application.gamegeneration.SchedulePlanner.CategoryInput;
import ch.uhc_yetis.nightmanager.application.gamegeneration.dto.ProposalPayload;
import ch.uhc_yetis.nightmanager.application.gamegeneration.dto.ProposedGameDto;
import ch.uhc_yetis.nightmanager.application.gamegeneration.dto.ScheduleBreakDto;
import ch.uhc_yetis.nightmanager.application.gamegeneration.dto.TeamRefDto;
import ch.uhc_yetis.nightmanager.domain.model.CategoryType;
import ch.uhc_yetis.nightmanager.domain.model.GameType;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class SchedulePlannerTest {

    private static final LocalDateTime START = LocalDateTime.of(2026, 5, 1, 8, 0);

    private static CategoryInput category(long id, CategoryType type, int teamCount) {
        List<TeamRefDto> teams = new ArrayList<>();
        for (int i = 0; i < teamCount; i++) {
            TeamRefDto team = new TeamRefDto();
            team.setRef("team-" + id + "-" + i);
            team.setName("T" + id + "-" + i);
            team.setExistingTeamId(id * 1000 + i);
            teams.add(team);
        }
        return new CategoryInput(id, "Cat" + id, type, teams);
    }

    private static ProposalPayload plan(int halls, List<ScheduleBreakDto> breaks, CategoryInput... categories) {
        List<Long> hallIds = new ArrayList<>();
        for (long h = 1; h <= halls; h++) {
            hallIds.add(h);
        }
        return SchedulePlanner.plan(List.of(categories), hallIds, START, breaks);
    }

    private static LocalDateTime end(ProposedGameDto game) {
        return game.getStartDate().plusMinutes(SchedulePlanner.GAME_MINUTES);
    }

    private static LocalDateTime maxEnd(List<ProposedGameDto> games) {
        return games.stream().map(SchedulePlannerTest::end).max(Comparator.naturalOrder()).orElseThrow();
    }

    private static LocalDateTime minStart(List<ProposedGameDto> games) {
        return games.stream().map(ProposedGameDto::getStartDate).min(Comparator.naturalOrder()).orElseThrow();
    }

    private static void assertNoOverlapPerHallAndTeam(List<ProposedGameDto> games) {
        for (ProposedGameDto a : games) {
            for (ProposedGameDto b : games) {
                if (a == b || !a.getStartDate().isBefore(end(b)) || !b.getStartDate().isBefore(end(a))) {
                    continue;
                }
                assertNotEquals(a.getHallId(), b.getHallId(), "two games in one hall at once");
                Set<String> teamsA = Set.of(a.getTeamHome().getRef(), a.getTeamGuest().getRef());
                assertFalse(teamsA.contains(b.getTeamHome().getRef()) || teamsA.contains(b.getTeamGuest().getRef()), "team plays twice at once");
            }
        }
    }

    private static List<ProposedGameDto> byType(ProposalPayload payload, GameType type) {
        return payload.getGames().stream().filter(g -> g.getType() == type).collect(Collectors.toList());
    }

    private static List<ProposedGameDto> groupGamesOf(ProposalPayload payload, String categoryRef) {
        return payload.getGames().stream()
                .filter(g -> g.getType() == GameType.GROUP_STAGE && g.getCategoryRef().equals(categoryRef))
                .sorted(Comparator.comparing(ProposedGameDto::getStartDate)).collect(Collectors.toList());
    }

    @Test
    void singleCategoryPlaysFiveRoundsWithoutRematch() {
        ProposalPayload payload = plan(2, null, category(1, CategoryType.SINGLE_CATEGORY, 6));
        List<ProposedGameDto> group = byType(payload, GameType.GROUP_STAGE);
        assertEquals(5 * 3, group.size());
        Set<String> pairings = new HashSet<>();
        for (ProposedGameDto g : group) {
            List<String> pair = Arrays.asList(g.getTeamHome().getRef(), g.getTeamGuest().getRef());
            Collections.sort(pair);
            assertTrue(pairings.add(pair.toString()), "rematch");
        }
        assertEquals(2, byType(payload, GameType.SEMI_FINAL).size());
        assertEquals(2, byType(payload, GameType.FINAL).size());
        assertNoOverlapPerHallAndTeam(payload.getGames());
    }

    @Test
    void blocksAreOneRoundInOneHallAndAlternate() {
        ProposalPayload payload = plan(2, null,
                category(1, CategoryType.SINGLE_CATEGORY, 6),
                category(2, CategoryType.SINGLE_CATEGORY, 6),
                category(3, CategoryType.SINGLE_CATEGORY, 6));
        for (String ref : List.of("existing-1", "existing-2", "existing-3")) {
            List<ProposedGameDto> games = groupGamesOf(payload, ref);
            Long previousHall = null;
            for (int block = 0; block < games.size() / 3; block++) {
                Set<Long> halls = games.subList(block * 3, block * 3 + 3).stream().map(ProposedGameDto::getHallId).collect(Collectors.toSet());
                assertEquals(1, halls.size(), "block must be in one hall");
                Long hall = halls.iterator().next();
                assertNotEquals(previousHall, hall, "category must switch hall every round");
                previousHall = hall;
            }
        }
        // category 1 -> hall 1, category 2 -> hall 2, category 3 queues behind category 1 in hall 1
        assertEquals(1L, groupGamesOf(payload, "existing-1").get(0).getHallId());
        assertEquals(2L, groupGamesOf(payload, "existing-2").get(0).getHallId());
        assertEquals(1L, groupGamesOf(payload, "existing-3").get(0).getHallId());
        assertEquals(START.plusMinutes(30), groupGamesOf(payload, "existing-3").get(0).getStartDate());
        assertNoOverlapPerHallAndTeam(payload.getGames());
    }

    @Test
    void twoCategoriesSwitchHallsEveryRound() {
        ProposalPayload payload = plan(2, null,
                category(1, CategoryType.SINGLE_CATEGORY, 4),
                category(2, CategoryType.SINGLE_CATEGORY, 4));
        for (String ref : List.of("existing-1", "existing-2")) {
            List<ProposedGameDto> games = groupGamesOf(payload, ref);
            for (int block = 1; block < games.size() / 2; block++) {
                assertNotEquals(games.get(block * 2 - 2).getHallId(), games.get(block * 2).getHallId());
            }
        }
    }

    @Test
    void unevenCategoriesNeverOverlapTeams() {
        ProposalPayload payload = plan(2, null,
                category(1, CategoryType.SINGLE_CATEGORY, 10),
                category(2, CategoryType.SINGLE_CATEGORY, 4),
                category(3, CategoryType.SINGLE_CATEGORY, 5));
        assertNoOverlapPerHallAndTeam(payload.getGames());
    }

    @Test
    void yetisCupSplitsAfterTwoRoundsAndPlaysThreeInEachHalf() {
        ProposalPayload payload = plan(2, null, category(1, CategoryType.YETIS_CUP, 20));
        List<ProposedGameDto> main = groupGamesOf(payload, "existing-1");
        assertEquals(2 * 10, main.size());
        assertTrue(main.stream().noneMatch(ProposedGameDto::isPlaceholder));

        LocalDateTime mainEnd = maxEnd(main);
        for (String half : List.of("virtual-1-winner", "virtual-1-loser")) {
            List<ProposedGameDto> games = groupGamesOf(payload, half);
            assertEquals(3 * 5, games.size());
            assertTrue(games.stream().allMatch(ProposedGameDto::isPlaceholder));
            assertTrue(games.stream().allMatch(game ->
                    (game.getTeamHome().getName() + game.getTeamGuest().getName()).contains(half.equals("virtual-1-winner") ? "Winner" : "Loser")));
            assertTrue(games.stream().allMatch(game ->
                    !game.getTeamHome().getName().contains("Setzung") && !game.getTeamGuest().getName().contains("Setzung")));
            assertFalse(minStart(games).isBefore(mainEnd), "follow-up starts before round 2 ended");
        }
        assertEquals(4, byType(payload, GameType.SEMI_FINAL).size());
        assertEquals(4, byType(payload, GameType.FINAL).size());
        assertEquals(3, payload.getCategories().size());
        assertNoOverlapPerHallAndTeam(payload.getGames());
    }

    @Test
    void knockoutIsOneBlockAtTheEnd() {
        ProposalPayload payload = plan(2, null,
                category(1, CategoryType.SINGLE_CATEGORY, 6),
                category(2, CategoryType.YETIS_CUP, 8));
        assertFalse(minStart(byType(payload, GameType.SEMI_FINAL)).isBefore(maxEnd(byType(payload, GameType.GROUP_STAGE))));
        assertFalse(minStart(byType(payload, GameType.FINAL)).isBefore(maxEnd(byType(payload, GameType.SEMI_FINAL))));
        assertEquals(6, byType(payload, GameType.SEMI_FINAL).size());
        assertEquals(6, byType(payload, GameType.FINAL).size());
        assertNoOverlapPerHallAndTeam(payload.getGames());
    }

    @Test
    void bracketPairsStaySideBySideWithFirstGameInLowerHall() {
        for (int halls : List.of(2, 3, 4)) {
            ProposalPayload payload = plan(halls, null,
                    category(1, CategoryType.SINGLE_CATEGORY, 6),
                    category(2, CategoryType.SINGLE_CATEGORY, 6),
                    category(3, CategoryType.SINGLE_CATEGORY, 6));
            for (GameType type : List.of(GameType.SEMI_FINAL, GameType.FINAL)) {
                for (String ref : List.of("existing-1", "existing-2", "existing-3")) {
                    List<ProposedGameDto> pair = payload.getGames().stream()
                            .filter(g -> g.getType() == type && g.getCategoryRef().equals(ref)).collect(Collectors.toList());
                    assertEquals(2, pair.size());
                    assertEquals(pair.get(0).getStartDate(), pair.get(1).getStartDate());
                    assertTrue(pair.get(0).getHallId() < pair.get(1).getHallId(), "first game must be in lower hall");
                }
            }
            assertNoOverlapPerHallAndTeam(payload.getGames());
        }
    }

    @Test
    void singleHallRunsEverythingSequentially() {
        ProposalPayload payload = plan(1, null,
                category(1, CategoryType.SINGLE_CATEGORY, 4),
                category(2, CategoryType.YETIS_CUP, 8));
        assertNoOverlapPerHallAndTeam(payload.getGames());
        assertEquals(payload.getGames().size(), payload.getGames().stream().map(ProposedGameDto::getStartDate).distinct().count());
    }

    @Test
    void breaksPushBackFollowingGames() {
        ScheduleBreakDto afterRound = new ScheduleBreakDto();
        afterRound.setAfterRound(2);
        afterRound.setMinutes(30);
        ScheduleBreakDto beforeSemis = new ScheduleBreakDto();
        beforeSemis.setAfterStage(GameType.GROUP_STAGE);
        beforeSemis.setMinutes(20);
        ScheduleBreakDto beforeFinals = new ScheduleBreakDto();
        beforeFinals.setAfterStage(GameType.SEMI_FINAL);
        beforeFinals.setMinutes(15);

        ProposalPayload payload = plan(2, List.of(afterRound, beforeSemis, beforeFinals),
                category(1, CategoryType.SINGLE_CATEGORY, 4),
                category(2, CategoryType.SINGLE_CATEGORY, 4));

        List<ProposedGameDto> group = byType(payload, GameType.GROUP_STAGE);
        // 2 games per block, so rounds 1 and 2 are over after 40 minutes
        LocalDateTime round2End = START.plusMinutes(40);
        List<ProposedGameDto> round3 = group.stream().filter(g -> !g.getStartDate().isBefore(round2End)).collect(Collectors.toList());
        assertEquals(4, round3.size());
        assertEquals(round2End.plusMinutes(30), minStart(round3));

        assertEquals(maxEnd(group).plusMinutes(20), minStart(byType(payload, GameType.SEMI_FINAL)));
        assertEquals(maxEnd(byType(payload, GameType.SEMI_FINAL)).plusMinutes(15), minStart(byType(payload, GameType.FINAL)));
        assertNoOverlapPerHallAndTeam(payload.getGames());
    }
}
