# Game generation rules

## Categories
- **Normal**: partial round robin, 5 rounds (fewer if the full round robin is shorter), no rematch, ≥ 4 teams. Then semis + finals.
- **Yetis Cup** (≥ 8 teams): rounds 1–2 with all teams. Ranking splits into **Winner** (better half) and **Loser** (rest). Rounds 3–5 inside each half, then semis + finals per half.
  - Rounds 3–5 are placeholders until round 2 is done; `YetisCupGenerator` fills them (no rematch).
- Double categories: not supported (rejected).

## Planning in several runs
- A plan covers only the categories selected for it, e.g. children's categories in the morning, adults' in the afternoon.
- Select the categories of the first part, generate, edit and commit the plan. It has its own semis + finals and its own breaks.
- Categories that already have games are no longer offered, so the remaining categories can be planned afterwards in a second plan with its own start time.
- Plans are independent: the planner does not know games of earlier plans. Set the start time of a later plan after the end of the earlier one (finals + break) yourself; overlaps in the halls are not checked.

## Blocks
- One round of one category = one block = one hall, games back to back, 10 min each.
- Rounds run in order 1…5; inside a round: category 1, 2, 3 …
- Hall = position in round (+ round number) mod halls: cat 1 → hall 1, cat 2 → hall 2, cat 3 → hall 1 …
- Same category never plays two rounds in a row in the same hall (also with 2 categories).
- Halls run in parallel.
- A category's round starts only after its previous round ended (no team plays twice at once).
- Yetis rounds 3–5 start only after round 2 ended.

## Knockout (one block at the end, all categories together)
1. All semis: per category (Yetis: per half) 1v4 (lower hall) + 2v3 (higher hall) at the same time.
2. All finals: big final (lower hall id) + small final (higher hall id) at the same time.
- Starts only after every group game ended.
- Semis before finals.
- Fewer than 2 halls: games run one after another.

## Breaks
- All halls pause.
- After group round N, after the group stage (before semis), after the semis (before finals).
- Length in minutes, configurable per break.
