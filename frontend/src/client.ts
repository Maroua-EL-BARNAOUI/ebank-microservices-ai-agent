import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { Api, Credit, messageFrom, statusLabels } from './api';

interface CreditForm {
    amount: number;
    durationMonths: number;
}

interface Notification {
    reference: string;
    status: 'ACCEPTED' | 'REFUSED';
    reason: string;
    decidedAt: string;
}

interface LinkCode {
    code: string;
    expiresAt: string;
}

@Component({
    selector: 'ebank-client',
    imports: [CurrencyPipe, DatePipe],
    templateUrl: './client.html',
})
export class Client {
    private readonly api = inject(Api);
    protected readonly labels = statusLabels;
    protected readonly credits = signal<Credit[] | null>(null);
    protected readonly pending = signal<CreditForm | null>(null);
    protected readonly created = signal<Credit | null>(null);
    protected readonly notifications = signal<Notification[] | null>(null);
    protected readonly linked = signal<boolean | null>(null);
    protected readonly link = signal<LinkCode | null>(null);
    protected readonly error = signal('');
    protected readonly submitting = signal(false);
    protected readonly linking = signal(false);
    protected readonly tab = signal<'credits' | 'telegram' | 'notifications'>('credits');

    constructor() {
        void this.reload();
    }

    protected select(tab: 'credits' | 'telegram' | 'notifications'): void {
        this.tab.set(tab);
        this.error.set('');
        if (tab === 'credits') void this.reload();
        if (tab === 'telegram') void this.refreshLink();
        if (tab === 'notifications') void this.refreshNotifications();
    }

    protected review(event: SubmitEvent): void {
        event.preventDefault();
        const values = new FormData(event.currentTarget as HTMLFormElement);
        this.created.set(null);
        this.error.set('');
        this.pending.set({
            amount: Number(values.get('amount')),
            durationMonths: Number(values.get('durationMonths')),
        });
    }

    protected async submit(form: HTMLFormElement): Promise<void> {
        const input = this.pending();
        if (!input || this.submitting()) return;
        this.submitting.set(true);
        this.error.set('');
        try {
            const request = await this.api.request<Credit>('credits', input);
            this.created.set(request);
            this.pending.set(null);
            this.credits.update(items => [request, ...(items ?? [])]);
            form.reset();
        } catch (error) {
            this.error.set(messageFrom(error));
        } finally {
            this.submitting.set(false);
        }
    }

    protected async reload(): Promise<void> {
        try {
            this.credits.set(await this.api.request<Credit[]>('credits/mine'));
        } catch (error) {
            this.error.set(messageFrom(error));
        }
    }

    protected async refreshNotifications(): Promise<void> {
        this.error.set('');
        try {
            this.notifications.set(await this.api.request<Notification[]>('notifications'));
        } catch (error) {
            if (this.tab() === 'notifications') this.error.set(messageFrom(error));
        }
    }

    protected async refreshLink(): Promise<void> {
        try {
            const result = await this.api.request<{ linked: boolean }>('credits/telegram-link');
            this.linked.set(result.linked);
            if (result.linked) this.link.set(null);
        } catch (error) {
            this.error.set(messageFrom(error));
        }
    }

    protected async issueLink(): Promise<void> {
        this.linking.set(true);
        this.error.set('');
        try {
            this.link.set(await this.api.request<LinkCode>('credits/telegram-link', {}));
        } catch (error) {
            this.error.set(messageFrom(error));
        } finally {
            this.linking.set(false);
        }
    }
}
