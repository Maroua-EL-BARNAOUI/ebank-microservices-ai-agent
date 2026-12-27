import { CurrencyPipe, DatePipe, DecimalPipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { Api, Credit, Decision, messageFrom, statusLabels } from './api';

interface Dashboard {
    pending: number;
    accepted: number;
    refused: number;
    averageDecisionSeconds: number | null;
}

@Component({
    selector: 'ebank-advisor',
    imports: [CurrencyPipe, DatePipe, DecimalPipe],
    templateUrl: './advisor.html',
})
export class Advisor {
    private readonly api = inject(Api);
    protected readonly labels = statusLabels;
    protected readonly tab = signal<'dashboard' | 'credits'>('dashboard');
    protected readonly dashboard = signal<Dashboard | null>(null);
    protected readonly credits = signal<Credit[] | null>(null);
    protected readonly selected = signal<Credit | null>(null);
    protected readonly deciding = signal(false);
    protected readonly error = signal('');
    protected readonly feedback = signal('');
    protected from = '';
    protected to = '';
    private refreshNumber = 0;

    constructor() {
        void this.refresh();
    }

    protected select(tab: 'dashboard' | 'credits'): void {
        this.tab.set(tab);
        this.error.set('');
        void this.refresh();
    }

    protected async refresh(): Promise<void> {
        const request = ++this.refreshNumber;
        try {
            if (this.tab() === 'credits') {
                const credits = await this.api.request<Credit[]>('advisor/credits');
                if (request === this.refreshNumber) this.credits.set(credits);
            } else {
                const period = new URLSearchParams();
                if (this.from) period.set('from', this.from);
                if (this.to) period.set('to', this.to);
                const dashboard = await this.api.request<Dashboard>('advisor/credits/dashboard?' + period);
                if (request === this.refreshNumber) this.dashboard.set(dashboard);
            }
        } catch (error) {
            if (request === this.refreshNumber) this.error.set(messageFrom(error));
        }
    }

    protected filter(event: SubmitEvent): void {
        event.preventDefault();
        const values = new FormData(event.currentTarget as HTMLFormElement);
        this.from = String(values.get('from'));
        this.to = String(values.get('to'));
        this.error.set('');
        void this.refresh();
    }

    protected async decide(event: SubmitEvent): Promise<void> {
        event.preventDefault();
        const request = this.selected();
        if (!request || this.deciding()) return;
        const values = new FormData(event.currentTarget as HTMLFormElement);
        const decision = String(values.get('decision')) as Decision;
        const reason = String(values.get('reason')).trim();
        if (!reason) {
            this.error.set('Saisissez le motif de la décision.');
            return;
        }
        this.error.set('');
        this.feedback.set('');
        this.deciding.set(true);
        try {
            const result = await this.api.request<Credit>('advisor/credits/' + request.reference + '/decision', { decision, reason });
            this.credits.update(items => items?.map(item => item.reference === result.reference ? result : item) ?? []);
            this.selected.set(null);
            this.feedback.set('La décision a été enregistrée.');
        } catch (error) {
            this.error.set(messageFrom(error));
            await this.refresh();
        } finally {
            this.deciding.set(false);
        }
    }
}
