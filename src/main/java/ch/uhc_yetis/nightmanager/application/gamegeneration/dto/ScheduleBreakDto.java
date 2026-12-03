package ch.uhc_yetis.nightmanager.application.gamegeneration.dto;

import ch.uhc_yetis.nightmanager.domain.model.GameType;

/**
 * A pause in which all halls stay empty. Set either {@code afterRound}
 * (1-based group round) or {@code afterStage}: GROUP_STAGE = before the semis,
 * SEMI_FINAL = before the finals.
 */
public class ScheduleBreakDto {
    private Integer afterRound;
    private GameType afterStage;
    private int minutes;

    public Integer getAfterRound() {
        return afterRound;
    }

    public void setAfterRound(Integer afterRound) {
        this.afterRound = afterRound;
    }

    public GameType getAfterStage() {
        return afterStage;
    }

    public void setAfterStage(GameType afterStage) {
        this.afterStage = afterStage;
    }

    public int getMinutes() {
        return minutes;
    }

    public void setMinutes(int minutes) {
        this.minutes = minutes;
    }
}
