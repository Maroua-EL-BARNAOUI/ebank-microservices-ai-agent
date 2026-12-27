import { registerLocaleData } from '@angular/common';
import fr from '@angular/common/locales/fr';
import { Component, LOCALE_ID, inject, signal } from '@angular/core';
import { bootstrapApplication } from '@angular/platform-browser';
import { Advisor } from './advisor';
import { Auth } from './auth';
import { Client } from './client';

registerLocaleData(fr);

@Component({
    selector: 'ebank-app',
    imports: [Advisor, Client],
    template: `
        <header class="site-header">
            <div class="header-inner">
                <span class="brand"><span class="brand-icon" aria-hidden="true">E</span>E-Bank</span>
                @if (auth.loggedIn) {
                    <div class="session">
                        <span>{{ auth.displayName }}</span>
                        <button class="secondary" type="button" (click)="auth.logout()">Se déconnecter</button>
                    </div>
                }
            </div>
        </header>
        <main>
            @if (error()) {
                <p class="feedback error" role="alert">{{ error() }}</p>
            } @else if (!ready()) {
                <p role="status">Chargement de votre session…</p>
            } @else if (!auth.loggedIn) {
                <section class="panel login">
                    <h1>Vos demandes de crédit</h1>
                    <p>Connectez-vous pour accéder à votre espace E-Bank.</p>
                    <button class="primary" type="button" (click)="auth.login()">Se connecter</button>
                </section>
            } @else if (auth.hasRole('CONSEILLER')) {
                <ebank-advisor />
            } @else if (auth.hasRole('CLIENT')) {
                <ebank-client />
            } @else {
                <p role="alert">Votre compte ne dispose d’aucun rôle E-Bank.</p>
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

void bootstrapApplication(App, { providers: [{ provide: LOCALE_ID, useValue: 'fr-FR' }] });
