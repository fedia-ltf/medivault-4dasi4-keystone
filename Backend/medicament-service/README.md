# medicament-service — médicaments sensibles

Microservice de **Fedia Letaief** (MediVault, équipe Keystone). Il contrôle les médicaments **sensibles**
(Subutex, Méthadone, Ritaline…) vendus en pharmacie : quota mensuel par pharmacie, vente justifiée par une
ordonnance, sanction au 2e avertissement. Ce n'est pas un catalogue général (ni prix, ni stock, ni forme).

Port **8084** · base **H2 fichier** `medicament_db` · Swagger : <http://localhost:8084/swagger-ui.html>

## Lancer

```bash
mvn spring-boot:run          # ou ▶ sur MedicamentServiceApplication dans IntelliJ
mvn test                     # 69 tests
```

- La base est le fichier `data/medicament_db.mv.db` (créé au 1er lancement, ignoré par Git).
  Les données restent après l'arrêt. Pour repartir de zéro : arrêter le service et supprimer le dossier `data/`.
- Console H2 : <http://localhost:8084/h2-console> → JDBC URL `jdbc:h2:file:./data/medicament_db`, utilisateur `sa`, mot de passe vide.
- Au premier lancement, des données de démonstration sont créées (7 médicaments, quotas du mois, quelques ventes).
  Désactivation : `medivault.demo-data=false`.

## Modèle (documentation finale v2)

| Entité | Champs |
|---|---|
| `MedicamentSensible` | id, nomCommercial (unique), dci, categorie (`STUPEFIANT` / `PSYCHOTROPE` / `ABORTIF`), description\*, precautions\* |
| `Attribution` (quota) | id, pharmacieId (String), medicament, mois (`YearMonth`), quantiteAttribuee, quantiteVendue, avertissements, statut (`ACTIVE` / `SUSPENDUE`) · unique par (pharmacie, médicament, mois) |
| `VenteSensible` | id, patientId (String), ordonnanceId, ordonnanceCode\*, quantite, date, attribution |

\* attributs ajoutés pour l'affichage. `reste = quantiteAttribuee − quantiteVendue`. Une vente n'est **jamais** modifiée ni supprimée.

## API (toutes sous `/api`)

| Méthode | Route | Codes | Qui |
|---|---|---|---|
| CRUD | `/medicaments-sensibles` (`?categorie=&q=`) | 200 · 201 · 204 · 400 · 404 · 409 | admin |
| CRUD | `/attributions` (`?pharmacieId=&medicamentId=&mois=&statut=`) | 200 · 201 · 204 · 400 · 404 · 409 | admin |
| POST | `/attributions/lot` | 201 · 400 · 404 | admin |
| GET | `/attributions/{id}/bilan` | 200 · 404 | admin |
| POST | `/attributions/renouvellement?mois=AAAA-MM` | 200 | admin (RG4 à la main) |
| POST | `/ventes` | 201 · 400 · 403 · 404 · 409 · 503 | pharmacien, soin-domicile |
| GET | `/ventes` (`?pharmacieId=&medicamentId=&mois=`) · `/ventes/{id}` | 200 · 404 | admin |
| GET | `/disponibilites?medicamentId=` | 200 · 404 | médecin, patient |
| GET | `/tentatives-refusees` (`?pharmacieId=&medicamentId=&mois=&motif=`) | 200 | admin |
| GET | `/risques` (`?mois=AAAA-MM&aSurveiller=true`) | 200 | admin |
| GET | `/previsions` (`?pharmacieId=&medicamentId=&mois=`) · `/previsions/medicaments` | 200 | admin, médecin, patient |
| POST | `/medicaments-sensibles/{id}/retrait` (`{ "motif": "..." }`) | 200 · 400 · 403 · 404 · 409 | admin (retrait du marché) |
| POST | `/simulations` | 201 · 400 · 403 · 404 · 409 | admin (simulateur de crise) |
| GET | `/simulations` · `/simulations/{id}` · `/simulations/en-attente` | 200 · 403 · 404 | admin |
| POST | `/simulations/{id}/approuver` · `/simulations/{id}/rejeter` | 200 · 403 · 404 · 409 | admin |

Erreurs au format *Problem Details* (`title`, `status`, `detail`). Un refus de vente ajoute `avertissements` et `suspendue`.

## Qui a le droit de faire quoi (jeton Keycloak vérifié ici aussi)

Keycloak est vérifié deux fois :
1. **Gateway** : elle vérifie le jeton, puis transmet `X-User-Role` et `X-User-Id` (elle efface ceux envoyés par le client).
2. **Ce service** (`config/SecurityConfig.java`, Spring Security « resource server ») : il vérifie lui-même la signature
   du jeton avec les clés publiques du realm `medivault`. Sans jeton valide : **401**, même en appelant directement le port 8084.
   Le **rôle est lu dans le jeton** (`realm_access.roles`) : un faux en-tête `X-User-Role: ADMIN` ne sert à rien.
   - Ouvert sans jeton : `/actuator/health`, Swagger (`/v3/api-docs`, `/swagger-ui.html`), console H2.
   - `POST /api/ventes` sans jeton reste accepté : soin-domicile-service déclare la vente d'une injection par Feign, de service à service.
   - Activé dans Docker (`MEDIVAULT_SECURITY_ENABLED=true`) ; désactivé par défaut pour les tests et un lancement sans Keycloak.

| Action | Qui | Sinon |
|---|---|---|
| Lire (catalogue, quotas, ventes, disponibilités…) | tout utilisateur connecté | 401 sans jeton |
| Ajouter / modifier / supprimer un médicament ou un quota | **ADMIN** seulement | 403 |
| Déclarer une vente | **PHARMACIEN**, et seulement pour **sa** pharmacie (`X-User-Id` = `pharmacieId`) | 403 |

Un appel **interne** d'un autre microservice (sans en-tête de rôle, ex. soin-domicile-service qui déclare la vente d'une injection par Feign) est accepté.
Code : `config/ControleRoles.java` (médicaments et quotas) et `VenteController` (ventes) ; tests : `ControleRolesApiTests`.

## Règles métier

`POST /ventes` contrôle, dans l'ordre :

1. médicament inconnu → **404**
2. pharmacie inactive (user-service) → **403** · user-service ou ordonnance-service en panne → **503** (pas de vérification, pas de vente)
3. aucun quota ce mois-ci, ou quota `SUSPENDUE` → **403**
4. **RG1** ordonnance `VALIDEE` (ou `PARTIELLEMENT_DELIVREE`) qui contient ce médicament, sans dépasser la quantité prescrite → sinon **409** + 1 avertissement
5. **RG2** quota du mois suffisant → sinon **409** + 1 avertissement
6. **RG3** au 2e avertissement, le quota passe `SUSPENDUE` (événement `SanctionPharmacie`)
7. succès → **201**, quota mis à jour (verrou en base : pas de dépassement si deux ventes arrivent ensemble), événement `VenteSensibleEnregistree`

**RG4** : le 1er de chaque mois à 00h05 (`medivault.quota.renouvellement-cron`), `RenouvellementMensuel` garde le bilan
du mois précédent et crée les nouveaux quotas (même quantité, `ACTIVE`, 0 vente, 0 avertissement).
Remettre un quota `ACTIVE` avec `PUT /attributions/{id}` lève la sanction (avertissements remis à 0).

## Surveillance : historique des refus, score de risque, prévision (propres à ce service)

Ces trois fonctions ne dépendent d'aucun autre service : elles n'utilisent que les quotas, les ventes et les refus de ce service.

**Historique des refus** (`GET /tentatives-refusees`). Chaque tentative de vente refusée par `POST /ventes` est enregistrée :
pharmacie, médicament, ordonnance saisie, quantité, date, motif (`PHARMACIE_INACTIVE`, `AUCUN_QUOTA`, `PHARMACIE_SUSPENDUE`,
`ORDONNANCE_NON_JUSTIFIEE`, `QUOTA_EPUISE`) et détail. Comme une vente, une trace n'est jamais modifiée ni supprimée. Une panne d'un autre
service (503) n'est pas un refus de la pharmacie : elle n'est pas enregistrée.

**Score de risque** (`GET /risques`). Un score de 0 à 100 par pharmacie et par mois, somme de points toujours expliqués (champ `raisons`) :

| Indicateur | Points |
|---|---|
| vente refusée | 12 par refus (maximum 40) |
| avertissement (RG3) | 15 par avertissement (maximum 30) |
| quota suspendu | 25 |
| 40 % ou plus des boîtes vendues dans les 5 derniers jours du mois (au moins 10 boîtes) | 20 |
| 90 % du quota consommé avant le 20 du mois | 10 |

0-29 `FAIBLE` · 30-59 `MOYEN` · 60 et plus `ELEVE`. `?aSurveiller=true` ne garde que `MOYEN` et `ELEVE`.

**Prévision d'épuisement** (`GET /previsions`, `GET /previsions/medicaments`). Rythme = boîtes vendues ÷ jours écoulés du mois ;
jours restants = reste ÷ rythme. Résultat : la date d'épuisement prévue et une phrase (« À ce rythme, le quota sera épuisé vers le 23 novembre. »).
Niveaux : `OK`, `A_SURVEILLER` (épuisé avant la fin du mois à ce rythme), `ALERTE` (80 % du quota utilisé ou plus), `EPUISE`.

**Alerte à 80 %.** Quand une vente fait passer un quota de moins de 80 % à 80 % ou plus, le service publie **une seule fois**
l'événement `QuotaBientotEpuise` (`quota.bientot.epuise`). notification-service le transforme en notification (pharmacien et administrateur).

## Simulateur de crise + redistribution des quotas (administrateur)

Dans le front : bouton rond ⚡ en bas à droite (administrateur seulement), qui ouvre un panneau.

1. **Scénario** : `HAUSSE_DEMANDE` (+X % sur la demande à venir), `FERMETURE_PHARMACIE` (ses patients vont ailleurs) ou `BAISSE_STOCK` (−X % du stock national), sur tous les médicaments, une catégorie ou un médicament.
2. **Calcul, sans rien modifier** (statut `PROPOSEE`) : demande prévue de chaque quota du mois = vendu + rythme × jours restants ; on prend le surplus de ceux qui en ont trop pour le donner à ceux qui vont manquer, jamais sous ce qui est déjà vendu ; le total proposé est toujours égal au stock disponible. Résultat : ruptures et boîtes manquantes avant → après, une ligne par quota, des remarques.
3. **Décision** : `approuver` applique les quotas et publie `quota.redistribue` (un message par pharmacie) → le pharmacien reçoit une notification ; `rejeter` ne change rien.
4. **Automatique** : quand l'administrateur désactive le compte d'une pharmacie (user-service), une proposition « fermeture » est créée toute seule (pastille rouge sur le bouton).

Le rôle vient de l'en-tête `X-User-Role` posé par la Gateway à partir du jeton Keycloak : un autre rôle reçoit 403.

**Retrait du marché** (rappel de lot, interdiction), bouton dans la page admin : le médicament est marqué retiré (date + motif, l'historique est gardé), ses quotas du mois et des mois suivants passent `SUSPENDUE`, plus aucune vente (403, motif `MEDICAMENT_RETIRE`) ni nouveau quota (409), et l'événement `MedicamentRetire` (`medicament.retire`) part vers soin-domicile-service, qui annule les injections prévues avec ce médicament (sa règle RG8).

**Sécurité patient** : avant une vente, les allergies du dossier du patient (dossier-service) sont comparées au nom et à la DCI du médicament ; si l'une correspond, la vente est refusée (409, motif `ALLERGIE_PATIENT`), sans avertissement pour la pharmacie.

## Communications

| | Détail |
|---|---|
| Synchrone | Feign → `ordonnance-service` `GET /api/ordonnances/code/{code}` et `GET /api/ordonnances/medicament/{id}?statut=` (boîtes prescrites pas encore délivrées, simulateur) · Feign → `user-service` `GET /api/utilisateurs/{id}` (champ `actif` : vente et pharmacies fermées du simulateur) · Feign → `dossier-service` `GET /api/dossiers/patient/{id}/allergies` (avant une vente) |
| Asynchrone (publie) | `VenteSensibleEnregistree` (`vente.sensible.enregistree` → ordonnance-service), `SanctionPharmacie` (`pharmacie.sanction` → notification-service), `QuotaBientotEpuise` (`quota.bientot.epuise` → notification-service), `QuotaRedistribue` (`quota.redistribue` → notification-service), `MedicamentRetire` (`medicament.retire` → soin-domicile-service, RG8) sur l'exchange `medivault.events` |
| Asynchrone (consomme) | `utilisateur.statut.modifie` (user-service), file `medicament.utilisateur-statut` : pharmacie désactivée → proposition de redistribution |
| Panne | Resilience4j + fallback → 503 ; RabbitMQ arrêté → la vente reste valide, l'échec est seulement journalisé |

`medivault.integration.mode` dans `application.properties` :
- `simule` (par défaut) : ordonnances et comptes fictifs, pour travailler seul (`ORD-2026-0101`, `ORD-2026-0102` valides ; `ORD-2026-0103` seulement les médicaments 1 et 3 ; `ORD-2026-0104` en attente ; `ORD-2026-0105` délivrée ; pharmacie `off-…` inactive).
- `reel` : vrais appels Feign (Eureka, ordonnance-service et user-service lancés).

Contrats vérifiés dans le code des autres services : `GET /api/ordonnances/code/{code}` (champs `id`, `code`, `patientId`, `statut`, `lignes[medicamentId, quantite]`) dans la branche `feature/ordonnance-service`, et `GET /api/utilisateurs/{id}` (champ `actif`) dans le user-service. Pas encore testés ensemble (il faut MongoDB pour le user-service).

## Docker

Le service se lance dans un conteneur : aucun Java ni Maven n'est nécessaire sur le PC.

```bash
# Seul, avec un RabbitMQ (docker-compose.yml de ce dossier)
docker compose up -d --build        # puis http://localhost:8084/swagger-ui.html
docker compose down                 # arrêter (les données restent dans le volume)
docker compose down -v              # tout effacer, données comprises

# Ou l'image seule
docker build -t medicament-service .
docker run -p 8084:8084 -v medicament-data:/app/data medicament-service
```

Variables d'environnement (valeurs par défaut entre parenthèses) :

| Variable | Rôle |
|---|---|
| `DATA_DIR` (`/app/data` dans Docker) | Dossier de la base H2 : à mettre dans un **volume**, sinon les données sont perdues |
| `INTEGRATION_MODE` (`simule`) | `reel` = vrais appels vers ordonnance-service et user-service |
| `DEMO_DATA` (`true`) | Crée des données d'exemple au premier lancement (base vide) |
| `DEMO_USER_SERVICE_URL` (vide) | Ex. `http://localhost:8081` : les quotas de démonstration visent alors les vraies pharmacies du user-service |
| `EUREKA_URL` (`http://localhost:8761/eureka/`) | Adresse d'Eureka. `EUREKA_CLIENT_ENABLED=false` pour s'en passer |
| `RABBITMQ_HOST` / `RABBITMQ_PORT` (`localhost` / `5672`) | Dans un conteneur, `localhost` n'est plus le PC : donner le nom du service RabbitMQ |
| `RABBITMQ_USER` / `RABBITMQ_PASSWORD` (`guest`) | Identifiants RabbitMQ |
| `CONFIG_SERVER_URL` | Adresse du Config Server (`SPRING_CLOUD_CONFIG_ENABLED=false` pour s'en passer) |

Dans le `docker-compose` commun de l'équipe, ce service s'inscrit dans Eureka sous le nom `medicament-service` (port 8084).
Si les services tournent sur des PC différents, ajouter `EUREKA_INSTANCE_IPADDRESS=<adresse IP du PC>` : sinon Eureka
publie l'adresse interne du conteneur, que les autres PC ne peuvent pas joindre.

## Où est le code

```
src/main/java/tn/esprit/medivault/medicament/
├─ entities/      MedicamentSensible, Attribution, VenteSensible, Categorie, StatutAttribution, YearMonthConverter
├─ repositories/  accès à la base (Spring Data JPA)
├─ dto/           objets échangés avec le client (Requete / Reponse)
├─ services/      MedicamentSensibleService, AttributionService, VenteService (le cœur : RG1 à RG3), SimulationService
├─ simulation/    Redistribution : le calcul du simulateur de crise (fonctions pures, testées seules)
├─ controllers/   MedicamentSensibleController, AttributionController, VenteController, DisponibiliteController, SimulationController
├─ clients/       OpenFeign vers ordonnance-service, user-service et dossier-service + plans B (fallback)
├─ verification/  VerificationExterne : version réelle (Feign) ou simulée
├─ messaging/     EvenementsPublisher (RabbitMQ), StatutUtilisateurListener (consomme)  ·  events/ : les événements
├─ scheduling/    RenouvellementMensuel (RG4)     ·  demo/ : données de démonstration
├─ exceptions/    erreurs → 404, 409, 503 (GlobalExceptionHandler)
└─ config/        Swagger, RabbitMQ, horloge
src/test/java/…   tests de l'API, des règles et des pannes
postman/          collection Postman
```
