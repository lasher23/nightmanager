import {Component, ElementRef, inject, OnInit, QueryList, signal, ViewChildren} from '@angular/core';
import {RoleService} from './service/role.service';
import {Router} from '@angular/router';
import {ChatService} from './service/chat.service';
import {HallService} from './service/hall.service';
import {SnackbarService} from './service/snackbar.service';
import {Subscription} from "rxjs";
import {SwUpdate} from "@angular/service-worker";
import {OneSignal} from "onesignal-ngx";
import {StompService} from "./stomp.service";
import { NotificationService } from './v2/pages/notifications/notification.service';
import {AuthService} from './auth/auth.service';
import {TournamentStore} from './service/tournament-store.service';
import {Tournament} from './model/Tournament';
import {CategoryService} from './service/category.service';
import {TeamService} from './service/team.service';
import {Category} from './model/Category';
import {Team} from './model/Team';

@Component({
    selector: 'app-root',
    templateUrl: './app.component.html',
    styleUrls: ['./app.component.scss'],
    standalone: false
})
export class AppComponent implements OnInit {
  navbarCollapsed = false;
  searchOpen = false;
  searchQuery = '';
  searchCategories: Category[] = [];
  searchTeams: Team[] = [];
  @ViewChildren('globalSearchInput') globalSearchInputs!: QueryList<ElementRef<HTMLInputElement>>;

  isReferee = false;
  lastChatCheckedDate: Date = new Date(Date.now());
  private subscription: Subscription;
  private gameStartSubscription: Subscription;

  updateAvailable = signal(false);

  constructor(
    private roleService: RoleService,
    private router: Router,
    private chatService: ChatService,
    private hallService: HallService,
    private snackbarService: SnackbarService,
    private oneSignal: OneSignal,
    private sw: SwUpdate,
    private authService: AuthService,
    private stompService: StompService,
    private categoryService: CategoryService,
    private teamService: TeamService,
  ) {
    sw.checkForUpdate().catch(console.log);
    sw.versionUpdates.subscribe(event => {
      if (event.type === 'VERSION_READY') {
        this.updateAvailable.set(true);
      }
    });
    this.oneSignal.init({
      appId: location.href.includes('localhost') ? 'acd8ce34-dd03-467d-8745-153dbf05a0d3' : 'a4c31416-21df-4dec-ad3b-202580f32eca',
    })
    .then(() => this.notificationService.triggerOneSignalReady())
    .catch(console.error);

    this.isReferee$.subscribe(referee => {
      if (referee) {
        this.gameStartSubscription = this.stompService.watch('/topic/game-started').subscribe(() => this.snackbarService.showMessage("Game Started"));
      } else {
        this.gameStartSubscription?.unsubscribe();
      }
    });
  }

  ngOnInit() {
    const url = new URL(window.location.href);
    if (url.searchParams.get('oidc_login') === '1') {
      url.searchParams.delete('oidc_login');
      window.history.replaceState(null, '', url.pathname + url.search + url.hash);
      void this.authService.login();
    }

    try {
      this.navbarCollapsed = localStorage.getItem('navbarCollapsed') === 'true';
    } catch (e) {
      this.navbarCollapsed = false;
    }
    // Subscribe to chat changes for referees and admins
    this.isReferee$.subscribe(referee => {
      this.isReferee = referee;
    });
    this.activeTournament$.subscribe(tournament => {
      if (tournament) {
        this.loadSearchData();
      } else {
        this.searchCategories = [];
        this.searchTeams = [];
      }
    });
    this.isGameOffice$.subscribe(isGameOffice => {
      this.subscription?.unsubscribe();
      if (this.isReferee || isGameOffice) {
        this.subscription = this.chatService.chatChanges$.subscribe(async () => {
          const hallIds: number[] = this.hallService.isHallSet()
            ? [(await this.hallService.getCurrentHall()).id]
            : [1, 2];
          for (const hallId of hallIds) {
            const chats = await this.chatService.getChatsByHall(hallId);
            if (chats.some(chat =>
              chat.createdDate &&
              new Date(chat.createdDate).getTime() > this.lastChatCheckedDate.getTime())) {
              this.snackbarService.showMessage('Neue Nachricht', 60000);
            }
            this.lastChatCheckedDate = new Date(Date.now());
          }
        });
      }
    });
  }

  applyUpdate() {
    this.sw.activateUpdate().then(() => document.location.reload());
  }

  toggleGlobalSearch(): void {
    this.searchOpen = !this.searchOpen;
    if (this.searchOpen) {
      setTimeout(() => {
        const visibleInput = this.globalSearchInputs.find(input => input.nativeElement.offsetParent !== null);
        visibleInput?.nativeElement.focus();
      });
    } else {
      this.searchQuery = '';
    }
  }

  closeGlobalSearch(): void {
    this.searchOpen = false;
    this.searchQuery = '';
  }

  matchingCategories(): Category[] {
    const query = this.searchQuery.trim().toLocaleLowerCase();
    return query
      ? this.searchCategories
        .filter(category => category.name?.toLocaleLowerCase().includes(query))
        .slice(0, 5)
      : [];
  }

  matchingTeams(): Team[] {
    const query = this.searchQuery.trim().toLocaleLowerCase();
    return query
      ? this.searchTeams
        .filter(team => team.name?.toLocaleLowerCase().includes(query))
        .slice(0, 5)
      : [];
  }

  private async loadSearchData(): Promise<void> {
    const categories = (await this.categoryService.getAllActive()).sort((a, b) => a.id - b.id);
    const teamsByCategory = await Promise.all(
      categories.map(category => this.teamService.getAllByCategory(category.id))
    );
    this.searchCategories = categories;
    this.searchTeams = teamsByCategory.flat().filter(team => !team.placeholder);
  }

  toggleNavbar() {
    this.navbarCollapsed = !this.navbarCollapsed;
    try {
      localStorage.setItem('navbarCollapsed', this.navbarCollapsed ? 'true' : 'false');
    } catch (e) {}
  }

  logout() {
    this.authService.logout();
  }

  login() {
    this.authService.login();
  }

  openChat() {
    this.router.navigateByUrl('referee/chats');
  }

  openGames() {
    this.router.navigateByUrl('referee/games');
  }

  protected readonly location = location;
  protected readonly document = document;

  private _roleService = inject(RoleService);
  isLoggedIn$   = this._roleService.isLoggedIn$;
  isReferee$    = this._roleService.isReferee$;
  isAdmin$      = this._roleService.isAdmin$;
  isGameOffice$ = this._roleService.isGameOffice$;
  isShotMaster$ = this._roleService.isShotMaster$;

  notificationService = inject(NotificationService);
  unreadNotificationCount$ = this.notificationService.unreadNotificationCount$;

  tournamentStore = inject(TournamentStore);
  tournaments$ = this.tournamentStore.tournaments$;
  activeTournament$ = this.tournamentStore.active$;

  selectTournament(tournament: Tournament): void {
    this.tournamentStore.setActive(tournament);
  }

  trackById(_: number, item: Tournament): number {
    return item.id;
  }
}

