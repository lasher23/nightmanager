import {Routes} from "@angular/router";
import {RoleGuard} from "../service/role.guard";

export const routes: Routes = [
  {
    path: "display",
    loadChildren: () => import("./pages/display/display.routes").then(d => d.routes)
  },
  {
    path: "shot-master",
    loadComponent: () => import("./pages/shot-master/shot-master.component").then(c => c.ShotMasterComponent),
  },
  {
    path: "notifications",
    loadComponent: () => import("./pages/notifications/notifications.component").then(c => c.NotificationsComponent)
  },
  {
    path: "public",
    loadChildren: () => import("./pages/public/public.routes").then(d => d.routes)
  },
  {
    path: "user-management",
    canActivate: [RoleGuard],
    data: {permission: "role:list"},
    loadChildren: () => import("./pages/user-management/user-management.routes").then(r => r.routes)
  },
  {
    path: "tournaments",
    canActivate: [RoleGuard],
    data: {permission: "tournament:create"},
    loadComponent: () => import("./pages/tournaments/tournaments.component").then(c => c.TournamentsComponent)
  },
  {
    path: "tournaments/registrations",
    canActivate: [RoleGuard],
    data: {permission: "registration_request:list"},
    loadComponent: () => import("./pages/tournaments/tournament-registrations.component").then(c => c.TournamentRegistrationsComponent)
  },
  {
    path: "tournaments/schedule-mail",
    canActivate: [RoleGuard],
    data: {permission: "tournament:create"},
    loadComponent: () => import("./pages/tournaments/tournament-schedule-mail.component").then(c => c.TournamentScheduleMailComponent)
  },
  {
    path: "tournaments/generate/:groupId",
    canActivate: [RoleGuard],
    data: {permission: "generation:create"},
    loadComponent: () => import("./pages/tournaments/tournament-generate.component").then(c => c.TournamentGenerateComponent)
  },
  {
    path: "games/generate",
    canActivate: [RoleGuard],
    data: {permission: "game_generation:list"},
    loadComponent: () => import("./pages/game-generation/game-generation-setup.component").then(c => c.GameGenerationSetupComponent)
  },
  {
    path: "games/generate/:id",
    canActivate: [RoleGuard],
    data: {permission: "game_generation:create"},
    loadComponent: () => import("./pages/game-generation/game-generation-editor.component").then(c => c.GameGenerationEditorComponent)
  },
  {
    path: "simulation",
    canActivate: [RoleGuard],
    data: {permission: "simulation:manage"},
    loadComponent: () => import("./pages/simulation/simulation.component").then(c => c.SimulationComponent)
  }
]
