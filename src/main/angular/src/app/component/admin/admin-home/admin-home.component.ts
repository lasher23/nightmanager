import {Component, OnInit} from '@angular/core';
import {ActivatedRoute} from "@angular/router";
import {takeUntilDestroyed} from "@angular/core/rxjs-interop";
import {Observable} from "rxjs";
import {StompService} from "../../../stomp.service";
import {PermissionService} from "../../../service/permission.service";

@Component({
    selector: 'app-admin-home',
    templateUrl: './admin-home.component.html',
    styleUrls: ['./admin-home.component.scss'],
    standalone: false
})
export class AdminHomeComponent implements OnInit {

  fullMode = false;
  hasFullAdminAccess$: Observable<boolean>;

  constructor(
    private activatedRoute: ActivatedRoute,
    private stompService: StompService,
    private permissionService: PermissionService,
  ) {
    this.hasFullAdminAccess$ = this.permissionService.has$('role:list');
    this.activatedRoute.queryParams.pipe(takeUntilDestroyed()).subscribe(params => {
      if (params.fullMode) {
        this.fullMode = true
      }
    })
  }

  ngOnInit() {
  }


  emitStartClicked() {
    this.stompService.publish({
      destination: "/topic/game-started",
      body: JSON.stringify({action: "startClicked"})
    })
  }
}
