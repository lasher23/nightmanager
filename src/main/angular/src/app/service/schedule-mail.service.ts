import {Injectable} from '@angular/core';
import {HttpProxyService} from './http-proxy.service';

export interface TeamScheduleInfo {
  teamId: number;
  teamName: string;
  email: string | null;
  gameCount: number;
}

export interface ScheduleSendResult {
  sent: string[];
  failed: {teamName: string; reason: string}[];
}

@Injectable({providedIn: 'root'})
export class ScheduleMailService {

  constructor(private http: HttpProxyService) {}

  preview(categoryId: number): Promise<TeamScheduleInfo[]> {
    return this.http.get<TeamScheduleInfo[]>('schedule-mails', {categoryId});
  }

  /** Sends to all teams of the category, or only to teamId if given. */
  send(categoryId: number, teamId: number | null, email?: string): Promise<ScheduleSendResult> {
    return this.http.post<ScheduleSendResult>('schedule-mails/send', {
      categoryId, teamId, email: email || null, baseUrl: window.location.origin,
    });
  }
}
