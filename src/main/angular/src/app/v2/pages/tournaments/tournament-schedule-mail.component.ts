import {Component, inject, signal} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {CategoryService} from '../../../service/category.service';
import {Category} from '../../../model/Category';
import {ScheduleMailService, ScheduleSendResult, TeamScheduleInfo} from '../../../service/schedule-mail.service';

@Component({
  selector: 'nm-tournament-schedule-mail',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="max-w-3xl mx-auto p-4">
      <h1 class="text-3xl font-bold">Spielplan versenden</h1>
      <p class="text-sm text-gray-500 mt-1 mb-6">
        Jedes Team erhält per E-Mail nur seine eigenen Spiele inkl. Links zur Website. Die Adresse stammt aus der Anmeldung (gleicher Teamname).
      </p>

      <label class="label" for="cat"><span class="label-text">Kategorie</span></label>
      <select id="cat" class="select select-bordered w-full" [ngModel]="categoryId()" (ngModelChange)="selectCategory($event)">
        <option [ngValue]="null" disabled>Bitte auswählen...</option>
        @for (c of categories(); track c.id) {
          <option [ngValue]="c.id">{{ c.name }}</option>
        }
      </select>

      @if (error()) { <div class="alert alert-error mt-4">{{ error() }}</div> }
      @if (result(); as r) {
        <div class="alert mt-4" [class.alert-success]="!r.failed.length" [class.alert-warning]="r.failed.length">
          <div>
            <div class="font-bold">{{ r.sent.length }} E-Mail(s) gesendet</div>
            @for (f of r.failed; track f.teamName) {
              <div class="text-sm">{{ f.teamName }}: {{ f.reason }}</div>
            }
          </div>
        </div>
      }

      @if (loading()) {
        <div class="flex justify-center py-8"><span class="loading loading-spinner loading-lg"></span></div>
      } @else if (categoryId() && teams().length) {
        <div class="card bg-base-200 mt-6">
          <div class="card-body p-4">
            <h2 class="font-bold">An abweichende Adresse senden</h2>
            <div class="flex flex-col sm:flex-row gap-2">
              <select class="select select-bordered select-sm flex-1" [ngModel]="customTeamId()" (ngModelChange)="selectCustomTeam($event)">
                <option [ngValue]="null" disabled>Team wählen...</option>
                @for (t of teams(); track t.teamId) {
                  <option [ngValue]="t.teamId">{{ t.teamName }}</option>
                }
              </select>
              <input type="email" class="input input-bordered input-sm flex-1" placeholder="E-Mail-Adresse"
                     [ngModel]="customEmail()" (ngModelChange)="customEmail.set($event)" />
              <button class="btn btn-sm btn-primary" [disabled]="sending() || !customTeamId() || !validEmail()" (click)="sendCustom()">
                @if (sendingTeam() === 'custom') { <span class="loading loading-spinner loading-xs"></span> }
                Senden
              </button>
            </div>
          </div>
        </div>

        <div class="flex justify-end mt-4">
          <button class="btn btn-primary btn-sm" [disabled]="sending() || !sendableCount()" (click)="send(null)">
            @if (sendingTeam() === 'all') { <span class="loading loading-spinner loading-xs"></span> }
            An alle senden ({{ sendableCount() }})
          </button>
        </div>
        <table class="table table-sm w-full mt-2">
          <thead><tr><th>Team</th><th>E-Mail</th><th>Spiele</th><th></th></tr></thead>
          <tbody>
            @for (t of teams(); track t.teamId) {
              <tr>
                <td class="font-medium">{{ t.teamName }}</td>
                <td class="text-sm" [class.text-error]="!t.email">{{ t.email || 'keine Adresse' }}</td>
                <td>{{ t.gameCount }}</td>
                <td class="text-right">
                  <button class="btn btn-xs btn-outline" [disabled]="sending() || !t.email || !t.gameCount" (click)="send(t)">
                    @if (sendingTeam() === t.teamId) { <span class="loading loading-spinner loading-xs"></span> }
                    Senden
                  </button>
                </td>
              </tr>
            }
          </tbody>
        </table>
      } @else if (categoryId()) {
        <p class="text-center text-gray-500 py-6">Keine Teams in dieser Kategorie.</p>
      }
    </div>
  `
})
export class TournamentScheduleMailComponent {
  private categoryService = inject(CategoryService);
  private mailService = inject(ScheduleMailService);

  categories = signal<Category[]>([]);
  categoryId = signal<number | null>(null);
  teams = signal<TeamScheduleInfo[]>([]);
  loading = signal(false);
  sendingTeam = signal<number | 'all' | 'custom' | null>(null);
  result = signal<ScheduleSendResult | null>(null);
  error = signal<string | null>(null);

  constructor() {
    this.categoryService.getAllActive().then(c => this.categories.set(c))
      .catch(e => this.error.set(this.msg(e, 'Fehler beim Laden')));
  }

  customTeamId = signal<number | null>(null);
  customEmail = signal('');

  validEmail(): boolean { return /^[^\s@,;]+@[^\s@,;]+\.[^\s@,;]+$/.test(this.customEmail().trim()); }

  selectCustomTeam(id: number | null): void {
    this.customTeamId.set(id);
    this.customEmail.set(this.teams().find(t => t.teamId === id)?.email ?? '');
  }

  async sendCustom(): Promise<void> {
    const id = this.categoryId();
    const teamId = this.customTeamId();
    if (!id || !teamId || !this.validEmail() || this.sending()) return;
    this.sendingTeam.set('custom');
    this.result.set(null);
    this.error.set(null);
    try {
      this.result.set(await this.mailService.send(id, teamId, this.customEmail().trim()));
    } catch (e: any) {
      this.error.set(this.msg(e, 'E-Mail konnte nicht gesendet werden'));
    } finally {
      this.sendingTeam.set(null);
    }
  }

  sending(): boolean { return this.sendingTeam() !== null; }

  sendableCount(): number { return this.teams().filter(t => t.email && t.gameCount).length; }

  async selectCategory(id: number | null): Promise<void> {
    this.categoryId.set(id);
    this.result.set(null);
    this.error.set(null);
    this.teams.set([]);
    this.customTeamId.set(null);
    this.customEmail.set('');
    if (!id) return;
    this.loading.set(true);
    try {
      this.teams.set(await this.mailService.preview(id));
    } catch (e: any) {
      this.error.set(this.msg(e, 'Fehler beim Laden'));
    } finally {
      this.loading.set(false);
    }
  }

  async send(team: TeamScheduleInfo | null): Promise<void> {
    const id = this.categoryId();
    if (!id || this.sending()) return;
    if (!team && !confirm(`Spielplan an ${this.sendableCount()} Teams senden?`)) return;
    this.sendingTeam.set(team ? team.teamId : 'all');
    this.result.set(null);
    this.error.set(null);
    try {
      this.result.set(await this.mailService.send(id, team ? team.teamId : null));
    } catch (e: any) {
      this.error.set(this.msg(e, 'E-Mail konnte nicht gesendet werden'));
    } finally {
      this.sendingTeam.set(null);
    }
  }

  private msg(e: any, fallback: string): string {
    return e?.error?.message ?? e?.error?.error ?? e?.message ?? fallback;
  }
}
