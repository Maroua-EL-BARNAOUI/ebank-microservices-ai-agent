# E-Bank

Application de démonstration pour déposer et suivre des demandes de crédit depuis Angular ou Telegram. Utilisez des comptes et des données fictifs.

## Démarrage local

Prérequis. Java 21, Maven 3.6.3 ou supérieur, Node.js 24.15 avec npm et Docker Compose v2. Exécutez les commandes Java depuis la racine du dépôt.

1. Copiez `.env.example` vers `.env`. Donnez une valeur distincte à chaque mot de passe et secret de service. Renseignez `OPENAI_API_KEY` pour le chatbot et les jetons des bots que vous souhaitez activer.
2. Démarrez Kafka, Keycloak et les deux bases PostgreSQL.

   ```sh
   docker compose up -d --wait
   mvn verify
   ```

3. Lancez les services ci-dessous dans des terminaux séparés. Démarrez Eureka en premier et attendez que les trois serveurs MCP écoutent sur leurs ports avant de lancer le chatbot.

   ```sh
   java -jar discovery-service/target/discovery-service-1.0.0-SNAPSHOT.jar
   java -jar customer-service/target/customer-service-1.0.0-SNAPSHOT.jar --spring.profiles.active=demo
   java -jar ebank-service/target/ebank-service-1.0.0-SNAPSHOT.jar
   java -jar credit-service/target/credit-service-1.0.0-SNAPSHOT.jar
   java -jar notification-service/target/notification-service-1.0.0-SNAPSHOT.jar
   java -jar gateway-service/target/gateway-service-1.0.0-SNAPSHOT.jar
   java -jar chatbot-service/target/chatbot-service-1.0.0-SNAPSHOT.jar
   ```

4. Lancez Angular et ouvrez [E-Bank](http://localhost:4200/). Les routes `/api/**` passent par le proxy Angular vers la Gateway. Si une route renvoie temporairement 503, attendez la mise à jour des registres Eureka.

   ```sh
   cd frontend
   npm ci
   npm start
   ```

| Composant | Port | Accès |
| --- | ---: | --- |
| Angular | 4200 | [Interface E-Bank](http://localhost:4200/) |
| Keycloak | 8090 | [Console](http://localhost:8090/admin/) et realm `ebank` |
| Eureka | 8761 | [Registre](http://127.0.0.1:8761/) |
| Gateway | 8080 | API publiques de l’application, avec jeton d’accès |
| Clients | 8081 | [Swagger UI](http://127.0.0.1:8081/swagger-ui/index.html) et `/mcp` |
| Comptes | 8082 | [Swagger UI](http://127.0.0.1:8082/swagger-ui/index.html) et `/mcp` |
| Chatbot | 8083 | `POST /api/chat`, également accessible via la Gateway |
| Crédit | 8084 | Crédit, association Telegram et `/mcp` interne |
| Notifications | 8085 | Notifications par client |
| PostgreSQL crédit et notifications | 5434, 5435 | Une base et un volume par service |
| Kafka | 9092 | Broker KRaft de démonstration |

### Comptes importés

| Compte | Rôle | Mot de passe |
| --- | --- | --- |
| `client.demo` | CLIENT | `DEMO_CLIENT_PASSWORD` |
| `client.second` | CLIENT | `DEMO_OTHER_PASSWORD` |
| `conseiller.demo` | CONSEILLER | `DEMO_ADVISOR_PASSWORD` |
| `admin` | Administration de Keycloak | `KEYCLOAK_ADMIN_PASSWORD` |

Le realm est importé au premier démarrage. Pour changer les mots de passe après l’import, utilisez la console d’administration. Le portail utilise Authorization Code avec PKCE S256. Les API valident la signature du jeton, l’émetteur, l’audience `ebank-api` et les rôles. Les demandes et les notifications appartiennent au sujet `sub` du jeton vérifié. Les accès historiques aux clients et aux comptes demandent le rôle CONSEILLER. Feign et le chatbot utilisent leurs comptes de service Keycloak.

### Variables

| Variable | Usage |
| --- | --- |
| `BANK_CLIENT_SECRET`, `CHATBOT_CLIENT_SECRET` | Identifiants confidentiels des comptes de service |
| `CREDIT_DB_PASSWORD`, `NOTIFICATION_DB_PASSWORD` | Mots de passe des deux bases PostgreSQL |
| `OPENAI_API_KEY`, `OPENAI_MODEL` | Chat Spring AI. Modèle par défaut `gpt-5.4-mini` |
| `TELEGRAM_BOT_TOKEN` | Long polling Telegram et parcours de crédit |
| `TELEGRAM_ALLOWED_IDS` | Liste d’identifiants autorisés pour les outils bancaires historiques dans Telegram |
| `DISCORD_BOT_TOKEN`, `DISCORD_ALLOWED_IDS` | Bot Discord et liste d’utilisateurs autorisés en message privé |
| `OIDC_ISSUER`, `OIDC_JWKS` | Surcharges de la configuration JWT. Émetteur local `http://localhost:8090/realms/ebank` |
| `KAFKA_BOOTSTRAP_SERVERS`, `EBANK_CREDIT_TOPIC`, `KAFKA_NOTIFICATION_GROUP` | Broker, topic et groupe décrits ci-dessous |
| `MCP_REQUEST_TIMEOUT` | Délai des requêtes MCP du chatbot, `30s` par défaut |

Les services Java acceptent les variables d’environnement et le fichier local `.env` au format `CLE=valeur`. Les fichiers d’exemple et le realm importé contiennent des références aux variables. Les volumes du Compose conservent les crédits, les associations, les notifications et les données Kafka après un redémarrage. Le profil `demo` remplit la base H2 en mémoire du service client avec deux profils bancaires fictifs.

## Architecture

```mermaid
flowchart LR
    C[Client et conseiller] --> A[Angular]
    U[Client Telegram] --> T[Bot Telegram privé]
    A <-->|Authorization Code avec PKCE| K[Keycloak]
    A -->|Jeton utilisateur| G[Spring Cloud Gateway]
    G -->|Dépôt Angular et décisions| R[credit-service]
    G -->|Notifications du client| N[notification-service]
    G -->|Chat REST conseiller| H[chatbot-service]
    G --> V[customer-service]
    G --> B[ebank-service]
    B -->|OpenFeign avec fallback Resilience4J| V
    E[Eureka] -. découverte .-> G
    R -. enregistrement .-> E
    N -. enregistrement .-> E
    V -. enregistrement .-> E
    B -. enregistrement .-> E
    T -->|Montant, durée, confirmation| H
    D[Discord privé] --> H
    H -->|Chat général| O[OpenAI]
    H -->|Vérifier et associer Telegram| R
    H -->|MCP dépôt confirmé et suivi| R
    H -->|MCP bancaire historique| B
    H -->|MCP clients historique| V
    H -->|Jeton de service| K
    B -->|Jeton de service| K
    R -->|Demande et événement dans la même transaction| P[(PostgreSQL crédit et outbox)]
    P -->|Relais après commit| F[Kafka]
    F -->|Événements de décision| N
    N -->|Insertion unique par eventId| Q[(PostgreSQL notifications)]
```

## Crédit, Telegram et Kafka

Le crédit accepte des montants de 0,01 à 999 999 999,99 MAD et des durées de 1 à 360 mois. Une demande commence **En attente**. Le conseiller peut l’accepter ou la refuser une fois avec un motif. Le tableau de bord filtre sur la date de dépôt, avec les deux bornes incluses en UTC. La moyenne concerne les demandes décidées dans la sélection.

Dans Telegram, créez un bot avec [BotFather](https://core.telegram.org/bots/tutorial#obtain-your-bot-token) et renseignez `TELEGRAM_BOT_TOKEN`. Lancez une seule instance de long polling. Dans Angular, le client ouvre l’onglet **Telegram** et génère un code. Il envoie `/lier CODE` au bot en privé dans les dix minutes. Un nouveau code remplace un code encore inutilisé. Un identifiant Telegram ne peut appartenir qu’à un seul compte client.

- `/credit` demande le montant et la durée, puis affiche la commande `CONFIRMER CODE`. Le code expire au bout de cinq minutes. `/annuler` abandonne l’échange. Après confirmation, le service utilise l’identité Telegram issue du message privé, résout le lien côté crédit et renvoie la référence. Une nouvelle tentative avec le même code conserve le même identifiant de dépôt.
- `/statut` affiche les dix demandes les plus récentes du client associé, y compris celles déposées sur Angular. `/statut RÉFÉRENCE` consulte une demande précise du même client.
- Pour le chat bancaire historique sur Telegram, configurez aussi `TELEGRAM_ALLOWED_IDS`. Configurez Discord avec un bot de test et `DISCORD_ALLOWED_IDS`. Les outils historiques fonctionnent en conversation privée pour les identifiants autorisés. [Configuration Discord](https://docs.discord.com/developers/quick-start/getting-started).

Kafka utilise `127.0.0.1:9092` depuis le poste et `kafka:29092` dans Compose. Le service crédit crée `ebank.credit.events.v1` avec trois partitions et une réplique en local. Le groupe `ebank-notifications-v1` reprend sur son dernier offset. Les événements sont `CREDIT_CREATED` et `CREDIT_DECIDED`, avec la référence UUID comme clé de partition et un `eventId` UUID distinct par événement. Le relais envoie après validation de la transaction et attend l’accusé de réception Kafka avant de marquer l’événement publié. Un envoi peut être rejoué. La base des notifications possède une clé primaire sur `event_id` et le consommateur confirme l’offset après l’écriture.

```sh
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:29092 --describe --topic ebank.credit.events.v1
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:29092 --describe --group ebank-notifications-v1
```

### API et vérifications

| Rôle | Méthode et route Gateway |
| --- | --- |
| CLIENT | `POST /api/credits` avec `amount` et `durationMonths` |
| CLIENT | `GET /api/credits/mine`, `GET /api/credits/mine/{reference}` |
| CLIENT | `GET /api/credits/telegram-link`, `POST /api/credits/telegram-link` |
| CLIENT | `GET /api/notifications` |
| CONSEILLER | `GET /api/advisor/credits`, `GET /api/advisor/credits/dashboard?from=AAAA-MM-JJ&to=AAAA-MM-JJ` |
| CONSEILLER | `POST /api/advisor/credits/{reference}/decision` avec `decision` (`ACCEPTED` ou `REFUSED`) et `reason` |
| CONSEILLER | `POST /api/chat` avec `message` et, pour reprendre un échange, `conversationId` |

accès’accès de conseiller issu du flux Keycloak. Dans Swagger UI, collez le même jeton dans **Authorize**. Pour MCP, ouvrez un client Streamable HTTP avec l’en-tête `Authorization: Bearer …`. Essayez `customer_list` à `http://127.0.0.1:8081/mcp` et `bank_get` à `http://127.0.0.1:8082/mcp` après création d’un compte. Les écritures via le chat bancaire demandent une confirmation dans la conversation d’origine. Les tests Java utilisent aussi le client MCP pour vérifier le serveur de crédit avec un jeton de service.

### Scénarios avec données fictives

1. Connectez `client.demo`, déposez un crédit sur Angular puis associez Telegram et déposez-en un second avec `/credit`. Vérifiez deux références et deux canaux.
2. Connectez `conseiller.demo`, traitez la demande Telegram avec un motif, puis comparez le tableau de bord et l’historique de `client.demo`.
3. Connectez `client.second`. La lecture par référence appartenant au premier client renvoie 404. Un jeton CLIENT reçoit 403 sur la décision et le tableau de bord.
4. Commencez `/credit` et interrompez l’échange avant confirmation. Vérifiez l’absence de création. Rejouez une confirmation réussie et vérifiez l’unicité de la demande.
5. Arrêtez le processus `notification-service`, prenez une décision, puis relancez le service. Actualisez l’onglet **Notifications** du client.
6. Rejouez sur Kafka le JSON d’une décision déjà traitée avec le même `eventId` et la même clé. Le client conserve une seule notification.
7. Envoyez `/statut` puis `/statut RÉFÉRENCE` depuis un compte associé. Une référence appartenant à un autre client est refusée.

Pour exécuter les tests PostgreSQL et Kafka en plus du socle, laissez Compose démarré et exportez les variables suivantes dans le terminal Maven. Utilisez les deux mots de passe déclarés dans `.env`. Les tests créent des schémas dédiés et, pour les notifications, leur propre topic et groupe Kafka.

```powershell
$config = ConvertFrom-StringData (Get-Content .env -Raw)
$env:CREDIT_DB_PASSWORD = $config.CREDIT_DB_PASSWORD
$env:NOTIFICATION_DB_PASSWORD = $config.NOTIFICATION_DB_PASSWORD
$env:CREDIT_TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:5434/credit'
$env:NOTIFICATION_TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:5435/notifications'
mvn verify
cd frontend
npm run build
```

## Captures

Les captures ci-dessous proviennent de l’application locale avec les comptes fictifs importés.

| Espace client | Traitement conseiller |
| --- | --- |
| ![Dépôt et historique du client](docs/screenshots/espace-client.png) | ![Traitement d’une demande](docs/screenshots/traitement-conseiller.png) |

| Tableau de bord | Notifications |
| --- | --- |
| ![Tableau de bord conseiller](docs/screenshots/tableau-de-bord.png) | ![Notifications visibles après reprise](docs/screenshots/notifications.png) |

Les échanges Telegram ont été vérifiés dans les tests de conversation et via le serveur MCP avec PostgreSQL. La capture d’un échange sur Telegram et les essais sur les services externes Telegram, Discord et OpenAI restent à réaliser avec les jetons appropriés.

## Versions

- Java 21, Spring Boot 4.0.9, Spring Cloud 2025.1.4 et Spring AI 2.0.4. [Prérequis Spring Boot](https://docs.spring.io/spring-boot/4.0/system-requirements.html), [Spring Cloud](https://spring.io/blog/2026/10/23/spring-cloud-2025-1-4-has-been-released/), [Spring AI](https://spring.io/blog/2026/12/18/spring-ai-2-1-1-and-2-0-4-available-now/).
- Angular 21.2.15 avec TypeScript 5.9.3, Keycloak 26.8.3 et `keycloak-js` 26.2.5. [Compatibilité Angular](https://angular.dev/reference/versions), [Keycloak](https://www.keycloak.org/2026/12/keycloak-2683-released), [adaptateur JavaScript](https://github.com/keycloak/keycloak-js/releases/tag/26.2.5).
- PostgreSQL 17.9 et Kafka 4.2.2. [PostgreSQL](https://www.postgresql.org/docs/release/17.9/), [Kafka](https://kafka.apache.org/42/getting-started/quickstart/).
