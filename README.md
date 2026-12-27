# E-bank avec microservices et agent conversationnel

Projet de démonstration en Java 21. Les clients et les comptes ont chacun leur base H2 en mémoire. Utiliser des identités fictives pour les tests, y compris dans les messages envoyés au modèle.

## Architecture et ports

| Service | Adresse locale | Rôle |
| --- | --- | --- |
| `discovery-service` | [127.0.0.1:8761](http://127.0.0.1:8761/) | Registre Eureka |
| `gateway-service` | [127.0.0.1:8080](http://127.0.0.1:8080/api/customers) | Routage des API métier via Eureka avec `lb://` |
| `customer-service` | [127.0.0.1:8081](http://127.0.0.1:8081/swagger-ui/index.html) | CRUD clients, Swagger UI et MCP |
| `ebank-service` | [127.0.0.1:8082](http://127.0.0.1:8082/swagger-ui/index.html) | Comptes, opérations, Swagger UI et MCP |
| `chatbot-service` | `127.0.0.1:8083` | Spring AI, OpenAI, client MCP, REST, Telegram et Discord |

```mermaid
flowchart LR
    HTTP[Client REST] --> G[Gateway]
    G --> C[Customer Service]
    G --> B[Ebank Service]
    G -. découverte .-> E[Eureka]
    C -. enregistrement .-> E
    B -. enregistrement et découverte .-> E
    B -->|OpenFeign et Resilience4J| C
    C --> CH[(H2 clients)]
    B --> BH[(H2 comptes et opérations)]
    CANAUX[REST Chat · Telegram · Discord] --> A[Chatbot Service]
    A --> O[OpenAI]
    A -->|MCP| C
    A -->|MCP| B
```

Versions fixées dans le réacteur Maven.

- Java 21 et Spring Boot 4.0.9. [Prérequis Spring Boot 4.0](https://docs.spring.io/spring-boot/4.0/system-requirements.html).
- Spring Cloud 2025.1.4, basé sur Spring Boot 4.0.9. [Annonce Spring Cloud 2025.1.4](https://spring.io/blog/2026/10/23/spring-cloud-2025-1-4-has-been-released/).
- Spring AI 2.0.4 pour Spring Boot 4.0/4.1. [Compatibilité Spring AI 2.0](https://spring.io/blog/2026/06/12/spring-ai-2-0-0-GA-available-now/), [version 2.0.4](https://spring.io/blog/2026/12/18/spring-ai-2-1-1-and-2-0-4-available-now/).
- springdoc-openapi 3.0.3 et JDA 6.6.0. [Matrice springdoc](https://springdoc.org/#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot), [version JDA](https://github.com/discord-jda/JDA/releases/tag/v6.6.0).

## Configuration

Installer un JDK 21 et Maven 3.6.3 ou supérieur. Pour le chatbot, définir les variables d'environnement ou copier `.env.example` vers `.env` à la racine. Le format du fichier est `CLE=valeur` sans guillemets.

| Variable | Valeur ou rôle |
| --- | --- |
| `OPENAI_API_KEY` | Clé requise pour démarrer le chatbot avec OpenAI |
| `OPENAI_MODEL` | Modèle de chat avec appel d'outils, `gpt-5.4-mini` par défaut |
| `OPENAI_BASE_URL` | `https://api.openai.com` par défaut |
| `TELEGRAM_BOT_TOKEN` | Jeton Telegram, requis pour activer ce bot |
| `TELEGRAM_ALLOWED_IDS` | Identifiants utilisateur numériques autorisés, séparés par des virgules |
| `DISCORD_BOT_TOKEN` | Jeton Discord, requis pour activer ce bot |
| `DISCORD_ALLOWED_IDS` | Identifiants utilisateur numériques autorisés, séparés par des virgules |
| `CUSTOMER_MCP_URL` | URL de base MCP clients, `http://127.0.0.1:8081` par défaut |
| `BANK_MCP_URL` | URL de base MCP comptes, `http://127.0.0.1:8082` par défaut |
| `EUREKA_URL` | Variable des services métier et de la Gateway, `http://127.0.0.1:8761/eureka/` par défaut |
| `CUSTOMER_SERVICE_URL` | URL directe facultative du service client pour les tests de Feign. Vide par défaut, ce qui active la résolution via Eureka |

L'accès OpenAI doit permettre le modèle configuré. Les jetons restent dans l'environnement local. Chaque bot s'active lorsque son jeton et au moins un identifiant valide sont configurés. Les bots répondent uniquement aux messages privés des utilisateurs de leur liste.

Les services écoutent sur l'interface locale. Les API métier et MCP sont des accès directs de test et exécutent immédiatement les écritures. Le chatbot ajoute sa confirmation sur chacun de ses trois canaux. Le profil `demo` initialise deux clients fictifs dans `customer-service`. Les données H2 disparaissent au redémarrage du service qui les héberge. Supprimer un client conserve l'identifiant de référence et l'historique de ses comptes existants.

## Démarrage

Exécuter depuis la racine du dépôt.

```sh
mvn verify
```

Exécuter chaque commande dans un terminal distinct. Attendre que le service écoute avant de passer au suivant.

```sh
java -jar discovery-service/target/discovery-service-1.0.0-SNAPSHOT.jar
java -jar customer-service/target/customer-service-1.0.0-SNAPSHOT.jar --spring.profiles.active=demo
java -jar ebank-service/target/ebank-service-1.0.0-SNAPSHOT.jar
java -jar gateway-service/target/gateway-service-1.0.0-SNAPSHOT.jar
java -jar chatbot-service/target/chatbot-service-1.0.0-SNAPSHOT.jar
```

Attendre l'apparition de `CUSTOMER-SERVICE` et `EBANK-SERVICE` dans [Eureka](http://127.0.0.1:8761/) et la mise à jour du registre de la Gateway. Pour tester uniquement les API métier, les quatre premières commandes suffisent.

## API métier

Utiliser la Gateway sur le port 8080. Consulter les contrats détaillés dans Swagger UI pour [les clients](http://127.0.0.1:8081/swagger-ui/index.html) et [les comptes](http://127.0.0.1:8082/swagger-ui/index.html).

| Méthode | Route | Corps ou paramètres |
| --- | --- | --- |
| GET, POST | `/api/customers` | POST avec `firstName`, `lastName`, `email` |
| GET, PUT, DELETE | `/api/customers/{id}` | PUT avec les trois champs du client |
| GET, POST | `/api/accounts` | GET avec `?customerId=1`, POST avec `{"customerId":1}` |
| GET | `/api/accounts/{id}` | UUID du compte |
| GET | `/api/accounts/{id}/customer` | Charge le client associé via Feign |
| POST | `/api/accounts/{id}/credit`, `/api/accounts/{id}/debit` | `{"amount":25.50}` |
| POST | `/api/transfers` | `sourceId`, `destinationId`, `amount` |
| GET | `/api/accounts/{id}/operations` | `page=0&size=20` par défaut, taille maximale 100 |

Les opérations utilisent des MAD, avec des montants strictement positifs et au plus deux décimales. Une erreur de validation renvoie HTTP 400. Un e-mail déjà utilisé, un solde insuffisant ou un dépassement de capacité renvoie HTTP 409. Un virement effectue les deux écritures et enregistre les deux mouvements dans la même transaction. Les deux mouvements partagent un `transferId`. En cas d'indisponibilité du service client, les requêtes qui ont besoin de lui renvoient HTTP 503 et les consultations locales des comptes restent disponibles.

## Accès Keycloak

Copier `.env.example` vers `.env` et attribuer des valeurs distinctes aux trois mots de passe de démonstration, au mot de passe administrateur et aux deux secrets de service. Exécuter `docker compose up -d keycloak`. Le realm `ebank` importe `client.demo`, `client.second` et `conseiller.demo`. Les mots de passe proviennent respectivement de `DEMO_CLIENT_PASSWORD`, `DEMO_OTHER_PASSWORD` et `DEMO_ADVISOR_PASSWORD`.

Démarrer l’interface avec `cd frontend`, `npm ci` puis `npm start` et ouvrir http://localhost:4200/. Le client public `ebank-web` utilise Authorization Code avec PKCE S256. Les services vérifient l’émetteur, la signature et l’audience `ebank-api`. Les API bancaires historiques et le chat REST sont réservés au rôle CONSEILLER. L’outil **Authorize** de Swagger UI accepte le jeton d’accès du conseiller. Les tests des API et des outils doivent fournir un en-tête `Authorization: Bearer …`.

## MCP et chatbot

Connecter un client MCP compatible Streamable HTTP à `http://127.0.0.1:8081/mcp` puis à `http://127.0.0.1:8082/mcp`. Dans Postman, créer une requête **MCP**, choisir **Streamable HTTP**, se connecter puis lancer la liste des outils. Essayer `customer_list {}`, puis `customer_get {"id":1}`. Après avoir créé un compte via REST, essayer `bank_get {"id":"UUID_DU_COMPTE"}` et `bank_history {"id":"UUID_DU_COMPTE","page":0,"size":20}`. Les outils MCP monétaires attendent une chaîne décimale, par exemple `"25.50"`. [Client MCP dans Postman](https://learning.postman.com/docs/use/send-requests/protocols/mcp-requests/create).

Envoyer une première requête à `POST http://127.0.0.1:8083/api/chat` avec ce JSON.

```json
{"message":"Donne-moi les clients de démonstration."}
```

Réutiliser le `conversationId` de la réponse dans le JSON des tours suivants. Sans cet identifiant, le service ouvre une nouvelle conversation. La mémoire accepte jusqu'à 20 messages par conversation. Elle est en mémoire et expire après une heure d'inactivité ou au redémarrage. Pour Telegram et Discord, la conversation est rattachée au canal privé et à l'identifiant de l'utilisateur.

Pour une modification, demander par exemple de créditer de 10,25 MAD un compte en donnant son UUID. La réponse `CONFIRMATION_REQUIRED` récapitule l'opération exacte et ses paramètres. Envoyer `CONFIRMER <code>` dans la même conversation, dans un délai de cinq minutes. `ANNULER` ou un nouveau message ordinaire efface la proposition. Le code est à usage unique et le chatbot n'effectue aucun nouvel appel si le même code est rejoué. La confirmation déclenche le même outil MCP avec les paramètres affichés. Si le réseau coupe pendant l'écriture, consulter le solde ou l'historique avant de soumettre une nouvelle demande.

## Création des bots

### Telegram

1. Dans Telegram, ouvrir [@BotFather](https://t.me/BotFather) et lancer `/newbot`. Renseigner `TELEGRAM_BOT_TOKEN`.
2. Envoyer un premier message privé au bot. Avant de lancer le chatbot, appeler `getUpdates` avec le jeton depuis le poste local et relever `message.from.id` de son propre message. Configurer `TELEGRAM_ALLOWED_IDS` avec cet identifiant. [Création d'un bot et récupération du jeton](https://core.telegram.org/bots/tutorial#obtain-your-bot-token), [méthode getUpdates](https://core.telegram.org/bots/api#getupdates).
3. Démarrer le chatbot puis envoyer `/start` au bot en privé. Garder une seule instance en long polling et désactiver tout webhook précédemment configuré sur ce bot.

### Discord

1. Créer une application dans le [portail développeur Discord](https://discord.com/developers/applications). Dans **Bot**, générer le jeton et renseigner `DISCORD_BOT_TOKEN`.
2. Installer le bot sur un serveur de test avec la portée `bot`. Dans le client Discord, activer le mode développeur, copier son propre identifiant utilisateur et le placer dans `DISCORD_ALLOWED_IDS`. [Installation d'une application Discord](https://docs.discord.com/developers/quick-start/getting-started).
3. Démarrer le chatbot puis envoyer un message privé au bot depuis un compte de la liste. Configurer les paramètres de confidentialité du serveur Discord pour permettre les messages privés.

## Tests

La vérification locale a exécuté 18 tests Maven et les 27 requêtes de la collection Postman avec 47 assertions. Le parcours du chatbot a utilisé un serveur OpenAI simulé.

- `mvn verify` lance les tests JUnit. Ils couvrent le CRUD, la validation, les soldes, les débits concurrents, le rollback de virement, l'arrêt du serveur client, le circuit breaker et les appels aux deux serveurs MCP depuis un client Java. Les tests du chatbot couvrent les écritures en attente, le refus des codes provenant d'une autre conversation, l'expiration, l'annulation, le rejeu, la mémoire et les listes d'accès.
- Importer [la collection Postman](postman/ebank.postman_collection.json). Exécuter **Parcours métier** avec le profil `demo`. Exécuter **Agent OpenAI** ensuite avec le chatbot démarré et une clé configurée.
- Pour vérifier le fallback à la main, créer d'abord un compte et relever son UUID. Arrêter `customer-service`. Consulter `/api/accounts/{id}/customer` et vérifier HTTP 503. Consulter `/api/accounts/{id}` et vérifier HTTP 200 avec le même solde.
- Pour vérifier les intégrations réelles, lancer une lecture et un crédit via OpenAI, puis refaire le scénario en message privé sur Telegram et Discord. Vérifier le solde avant et après confirmation, rejouer le code et essayer depuis un compte absent de la liste d'autorisation. Tester aussi une seconde conversation REST sans `conversationId` et vérifier que son historique est indépendant.
