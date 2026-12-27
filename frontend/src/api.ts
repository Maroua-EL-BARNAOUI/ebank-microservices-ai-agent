import { Injectable, inject } from '@angular/core';
import { Auth } from './auth';

export type Status = 'PENDING' | 'ACCEPTED' | 'REFUSED';
export type Decision = Exclude<Status, 'PENDING'>;

export interface Credit {
    reference: string;
    clientId: string;
    amount: number;
    durationMonths: number;
    channel: 'ANGULAR' | 'TELEGRAM';
    status: Status;
    reason: string | null;
    submittedAt: string;
    decidedAt: string | null;
}

export const statusLabels: Record<Status, string> = {
    PENDING: 'En attente',
    ACCEPTED: 'Acceptée',
    REFUSED: 'Refusée',
};

export function messageFrom(error: unknown): string {
    return error instanceof Error ? error.message : 'La requête a échoué.';
}

@Injectable({ providedIn: 'root' })
export class Api {
    private readonly auth = inject(Auth);

    async request<T>(path: string, body?: object): Promise<T> {
        const token = await this.auth.accessToken();
        const headers = new Headers({ Authorization: 'Bearer ' + token, Accept: 'application/json' });
        if (body !== undefined) headers.set('Content-Type', 'application/json');
        const response = await fetch('/api/' + path, {
            method: body === undefined ? 'GET' : 'POST',
            headers,
            body: body === undefined ? undefined : JSON.stringify(body),
        });
        if (!response.ok) {
            const problem = await response.json().catch(() => null);
            const defaults: Record<number, string> = {
                400: 'Vérifiez les données saisies.',
                401: 'Votre session a expiré. Reconnectez-vous.',
                403: 'Votre compte ne dispose pas de cet accès.',
                503: 'Le service est momentanément indisponible.',
            };
            throw new Error(problem?.detail || defaults[response.status] || 'Le service est indisponible.');
        }
        return response.json() as Promise<T>;
    }
}
