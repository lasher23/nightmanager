import {Component, OnInit} from '@angular/core';
import {TeamService} from '../../../service/team.service';
import {Team} from '../../../model/Team';

@Component({
    selector: 'app-admin-teams',
    templateUrl: './admin-teams.component.html',
    styleUrls: ['./admin-teams.component.scss'],
    standalone: false
})
export class AdminTeamsComponent implements OnInit {
  teams: Team[] = [];
  teamsFiltered: Team[] = [];
  paymentSummaries: Array<{name: string; paid: number; total: number}> = [];
  displayedColumns = ['category', 'name', 'paid'];
  search: string = '';

  constructor(private teamService: TeamService) {
  }

  ngOnInit() {
    this.teamService.getAll().then(teams => teams.filter(team => !team.placeholder)).then(teams => {
      this.teams = teams.sort((a, b) =>
        (a.category?.name ?? '').localeCompare(b.category?.name ?? '') || a.name.localeCompare(b.name));
      this.teamsFiltered = this.teams;
      this.updatePaymentSummaries();
    });
  }

  filter() {
    this.teamsFiltered = this.teams.filter(team => team.name.toLowerCase().includes(this.search.toLowerCase()));
  }

  save(team: Team) {
    this.teamService.save(team).then(() => this.updatePaymentSummaries());
  }

  private updatePaymentSummaries(): void {
    const summaries = new Map<string, {name: string; paid: number; total: number}>();
    for (const team of this.teams) {
      const name = team.category?.name ?? 'Ohne Kategorie';
      const summary = summaries.get(name) ?? {name, paid: 0, total: 0};
      summary.total++;
      if (team.paid) {
        summary.paid++;
      }
      summaries.set(name, summary);
    }
    this.paymentSummaries = [...summaries.values()]
      .sort((a, b) => a.name.localeCompare(b.name));
  }
}
