import {Component, OnDestroy, OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {RouterLink} from '@angular/router';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {Category} from '../../../model/Category';
import {Game} from '../../../model/Game';
import {Hall} from '../../../model/Hall';
import {Team} from '../../../model/Team';
import {Tournament} from '../../../model/Tournament';
import {CategoryService} from '../../../service/category.service';
import {GameService} from '../../../service/game.service';
import {TeamService} from '../../../service/team.service';
import {TournamentStore} from '../../../service/tournament-store.service';

type ScheduleColor = 'blue' | 'orange';

interface ScheduleRow {
  startDate: Date;
  games: Record<number, Game>;
}

@Component({
  selector: 'app-admin-schedule-print',
  templateUrl: './admin-schedule-print.component.html',
  styleUrls: ['./admin-schedule-print.component.scss'],
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink]
})
export class AdminSchedulePrintComponent implements OnInit, OnDestroy {
  title = '';
  color: ScheduleColor = 'blue';
  categories: Category[] = [];
  games: Game[] = [];
  selectedCategoryIds = new Set<number>();
  selectedGames: Game[] = [];
  selectedCategories: Category[] = [];
  halls: Hall[] = [];
  scheduleRows: ScheduleRow[] = [];
  teamsByCategory: Record<number, Team[]> = {};
  loading = true;
  private activeTournament: Tournament | null = null;

  constructor(
    private categoryService: CategoryService,
    private gameService: GameService,
    private teamService: TeamService,
    tournamentStore: TournamentStore
  ) {
    tournamentStore.active$.pipe(takeUntilDestroyed()).subscribe(tournament => {
      this.activeTournament = tournament;
      if (tournament && !this.title) {
        this.title = tournament.name;
      }
    });
  }

  ngOnInit(): void {
    document.body.classList.add('schedule-print-open');
    this.load();
  }

  ngOnDestroy(): void {
    document.body.classList.remove('schedule-print-open');
  }

  isSelected(category: Category): boolean {
    return this.selectedCategoryIds.has(category.id);
  }

  toggleCategory(category: Category): void {
    if (this.isSelected(category)) {
      this.selectedCategoryIds.delete(category.id);
    } else {
      this.selectedCategoryIds.add(category.id);
    }
    this.refreshView();
    this.loadSelectedTeams();
  }

  toggleAll(): void {
    if (this.selectedCategoryIds.size === this.categories.length) {
      this.selectedCategoryIds.clear();
      this.refreshView();
      return;
    }
    this.selectedCategoryIds = new Set(this.categories.map(category => category.id));
    this.refreshView();
    this.loadSelectedTeams();
  }

  allCategoriesSelected(): boolean {
    return this.categories.length > 0 && this.selectedCategoryIds.size === this.categories.length;
  }

  teamsFor(category: Category): Team[] {
    return this.teamsByCategory[category.id] ?? [];
  }

  gameFor(row: ScheduleRow, hall: Hall): Game | undefined {
    return row.games[hall.id];
  }

  pauseFor(row: ScheduleRow): Game | undefined {
    return Object.values(row.games).find(game => game.pause);
  }

  eventLine(): string {
    if (!this.selectedGames.length) {
      return this.activeTournament?.dateFrom ? this.formatDate(new Date(this.activeTournament.dateFrom)) : '';
    }
    const starts = this.selectedGames.map(game => game.startDate.getTime());
    const first = new Date(Math.min(...starts));
    const last = new Date(Math.max(...starts));
    const date = this.sameDay(first, last)
      ? this.formatDate(first)
      : `${this.formatDate(first)} – ${this.formatDate(last)}`;
    return `${date}, ${this.formatTime(first)} – ${this.formatTime(last)} Uhr, ${this.halls.map(hall => hall.name).join(' / ')}`;
  }

  trackCategory(_index: number, category: Category): number {
    return category.id;
  }

  print(): void {
    if (!this.selectedCategories.length) {
      return;
    }
    window.print();
  }

  private async load(): Promise<void> {
    this.loading = true;
    try {
      const [categories, games] = await Promise.all([
        this.categoryService.getAllActive(),
        this.gameService.getAllGames()
      ]);
      this.categories = categories;
      this.games = games;
      this.selectedCategoryIds = new Set(categories.map(category => category.id));
      this.refreshView();
      await this.loadSelectedTeams();
    } finally {
      this.loading = false;
    }
  }

  private refreshView(): void {
    this.selectedCategories = this.categories.filter(category => this.isSelected(category));
    this.selectedGames = this.games
      .filter(game => game.pause || (game.category && this.isSelected(game.category)))
      .sort((a, b) => a.startDate.getTime() - b.startDate.getTime());

    const halls = new Map<number, Hall>();
    this.selectedGames.forEach(game => halls.set(game.hall.id, game.hall));
    this.halls = [...halls.values()].sort((a, b) => a.id - b.id);

    const rows = new Map<number, ScheduleRow>();
    this.selectedGames.forEach(game => {
      const time = game.startDate.getTime();
      const row = rows.get(time) ?? {startDate: game.startDate, games: {}};
      row.games[game.hall.id] = game;
      rows.set(time, row);
    });
    this.scheduleRows = [...rows.values()];
  }

  private async loadSelectedTeams(): Promise<void> {
    const categories = this.selectedCategories;
    const teams = await Promise.all(categories.map(category => this.teamService.getAllByCategory(category.id)));
    this.teamsByCategory = categories.reduce((result, category, index) => {
      result[category.id] = teams[index]
        .filter(team => !team.placeholder)
        .sort((a, b) => a.name.localeCompare(b.name, 'de'));
      return result;
    }, {} as Record<number, Team[]>);
  }

  private sameDay(a: Date, b: Date): boolean {
    return a.getFullYear() === b.getFullYear()
      && a.getMonth() === b.getMonth()
      && a.getDate() === b.getDate();
  }

  private formatDate(date: Date): string {
    return new Intl.DateTimeFormat('de-CH', {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
      year: 'numeric'
    }).format(date);
  }

  private formatTime(date: Date): string {
    return new Intl.DateTimeFormat('de-CH', {hour: '2-digit', minute: '2-digit'}).format(date);
  }
}
