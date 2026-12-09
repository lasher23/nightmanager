import {Component, OnInit} from '@angular/core';
import {Router} from '@angular/router';
import {HallService} from '../../../service/hall.service';
import {GameService} from '../../../service/game.service';
import {Game} from '../../../model/Game';
import {Hall} from '../../../model/Hall';

@Component({
    selector: 'app-referee-games',
    templateUrl: './referee-games.component.html',
    styleUrls: ['./referee-games.component.scss'],
    standalone: false
})
export class RefereeGamesComponent implements OnInit {
  games: Array<Game> = [];
  hall?: Hall;
  displayedColumns = ['startDate', 'teamHome', 'teamGuest'];

  constructor(private router: Router, private hallService: HallService, private gameService: GameService) {
  }

  async ngOnInit() {
    if (!this.hallService.isHallSet()) {
      await this.router.navigateByUrl('/referee/halls');
      return;
    }

    try {
      this.hall = await this.hallService.getCurrentHall();
      const games = await this.gameService.getAllGamesByHallAndNotCompleted(this.hall);
      this.games = this.gameService.sortGames(games);
    } catch {
      await this.router.navigateByUrl('/referee/halls');
    }
  }

  onGameClick(game: Game) {
    this.router.navigate(['/referee/games', game.id]);
  }

  switchHall() {
    this.router.navigateByUrl('/referee/halls');
  }
}
