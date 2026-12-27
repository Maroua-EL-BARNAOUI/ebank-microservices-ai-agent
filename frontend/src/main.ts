import { Component, inject, signal } from '@angular/core';
import { bootstrapApplication } from '@angular/platform-browser';
import { Auth } from './auth';

@Component({
    selector: 'ebank-app',
    template: `
        <main>
            <h1>E-Bank</h1>
            @if (error()) { <p role="alert">{{ error() }}</p> }
            @if (ready()) {
                @if (auth.loggedIn) {
                    <p>{{ auth.displayName }}</p>
                    <button type="button" (click)="auth.logout()">Se déconnecter</button>
                } @else {
                    <button type="button" (click)="auth.login()">Se connecter</button>
                }
            }
        </main>
    `,
})
class App {
    protected readonly auth = inject(Auth);
    protected readonly ready = signal(false);
    protected readonly error = signal('');

    constructor() {
        void this.auth.init().then(() => this.ready.set(true))
            .catch(() => this.error.set('La connexion à Keycloak est indisponible.'));
    }
}

void bootstrapApplication(App);
