import { Injectable } from '@angular/core';
import Keycloak from 'keycloak-js';

@Injectable({ providedIn: 'root' })
export class Auth {
    private readonly keycloak = new Keycloak({
        url: 'http://localhost:8090',
        realm: 'ebank',
        clientId: 'ebank-web',
    });

    init(): Promise<boolean> {
        return this.keycloak.init({ onLoad: 'check-sso', pkceMethod: 'S256', checkLoginIframe: false });
    }

    get loggedIn(): boolean {
        return this.keycloak.authenticated === true;
    }

    hasRole(role: 'CLIENT' | 'CONSEILLER'): boolean {
        return this.keycloak.hasRealmRole(role);
    }

    get displayName(): string {
        return this.keycloak.tokenParsed?.['name'] ?? '';
    }

    login(): Promise<void> {
        return this.keycloak.login({ redirectUri: location.origin + '/' });
    }

    logout(): Promise<void> {
        return this.keycloak.logout({ redirectUri: location.origin + '/' });
    }

    async accessToken(): Promise<string> {
        try {
            await this.keycloak.updateToken(30);
        } catch {
            this.keycloak.clearToken();
        }
        if (!this.keycloak.token) {
            throw new Error('Votre session a expiré. Reconnectez-vous.');
        }
        return this.keycloak.token;
    }
}
