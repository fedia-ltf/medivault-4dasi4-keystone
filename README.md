# MediVault

**Votre santé, en sécurité, dans un seul dossier.**

Projet réalisé dans le cadre du module **Applications Web Distribuées** à ESPRIT — année universitaire 2026-2027.

| | |
|---|---|
| **Équipe** | Keystone |
| **Classe** | 4DAS_I4 |
| **Encadrant** | M. Abdessalem Ghodbeni |
| **Gestion de projet** | [Tableau Trello](https://trello.com/b/F1iDFLDE/medivault) |

---

## Sommaire

1. [Présentation](#présentation)
2. [Fonctionnalités](#fonctionnalités)
3. [Architecture](#architecture)
4. [Communication entre microservices](#communication-entre-microservices)
5. [Contrats d'API](#contrats-dapi)
6. [Technologies](#technologies)
7. [Structure du dépôt](#structure-du-dépôt)
8. [Lancement du projet](#lancement-du-projet)
9. [Documentation](#documentation)
10. [Équipe](#équipe)

---

## Présentation

Aujourd'hui, chaque médecin, laboratoire ou pharmacie garde ses propres informations sur le patient, souvent sur papier. Le patient transporte lui-même ses ordonnances et ses résultats d'analyses, un médecin peut prescrire un médicament auquel le patient est allergique, et une même ordonnance papier peut être utilisée plusieurs fois.

**MediVault** est une plateforme web basée sur une architecture microservices qui donne à chaque patient un **dossier médical numérique unique**, consultable par un professionnel de santé (médecin ou laboratoire) uniquement avec l'accord du patient.

Le nom vient de *medi* (médical) et *vault* (coffre-fort) : MediVault est le coffre-fort de la santé du patient. **Keystone**, la clé de voûte, est l'équipe qui le construit.

> Périmètre : médecine générale et analyses biologiques courantes (sang, urine). L'imagerie médicale, la facturation et le remboursement sont hors périmètre. Toutes les données utilisées sont fictives.

---

## Fonctionnalités

### Patient
- Connexion (Keycloak), inscription, mot de passe oublié
- Consultation de son dossier médical : consultations, liens vers ses ordonnances, résultats d'analyses et soins réalisés
- Prise et annulation de rendez-vous chez un médecin ou au laboratoire, selon leurs disponibilités
- Consultation de ses ordonnances (téléchargement PDF)
- **Mes résultats d'analyses** : interprétation en couleur (Normal, Bas, Élevé) par rapport aux valeurs de référence
- Demande de soin à domicile (injection, prise de sang, pansement…) auprès d'une pharmacie

### Médecin
- Profil professionnel (cabinet, ville, jours et heures de travail, signature)
- Dossier du patient : ajout, modification et export PDF des consultations, avec les analyses demandées
- Rédaction d'ordonnances avec contrôle des allergies du dossier
- Suivi des analyses demandées (en attente de rendez-vous, au laboratoire, résultat disponible)
- Suivi des soins à domicile de ses patients

### Laboratoire (laborantin)
- Créneaux générés selon ses horaires ; rendez-vous d'analyses à venir
- Analyses à traiter : une analyse lui est confiée quand le patient confirme un rendez-vous au laboratoire
- Saisie des résultats, seulement par le laboratoire affecté, avec un compte actif et un accès ACTIF au dossier

### Pharmacien
- Vente de médicaments sensibles (stupéfiants, psychotropes, abortifs) sur présentation du code d'ordonnance, dans la limite du quota mensuel de la pharmacie
- Mise à jour du statut des ordonnances
- Soins à domicile : acceptation des demandes, affectation d'un infirmier (prévenu sur WhatsApp), rapport de visite

### Administrateur
- Gestion des comptes et des rôles
- Catalogue des médicaments sensibles, quotas mensuels par pharmacie, prévisions, risques et tentatives refusées
- Back-office des soins à domicile (statistiques)

---

## Architecture

![Architecture de MediVault](Documentation/Diagrams/architecture-detaillee.png)

L'application est composée de **sept microservices métier** et de composants d'infrastructure. Chaque microservice possède sa propre base de données et est développé par un membre de l'équipe ; `user-service` est commun à toute l'équipe.

| Microservice | Port | Responsabilité | Données gérées | Base | Responsable |
|---|---|---|---|---|---|
| `user-service` (commun) | 8081 | Comptes et rôles (Keycloak), connexion, profils et disponibilités des professionnels | Utilisateur, Professionnel | MongoDB | Toute l'équipe |
| `dossier-service` | 8082 | Dossier médical, consultations, accès au dossier (accordé par les rendez-vous), liens vers les autres services | Dossier, Consultation, AccesDossier, LienDossier | MySQL | Eya |
| `ordonnance-service` | 8083 | Rédaction et cycle de vie des ordonnances, contrôle des allergies, quantités délivrées | Ordonnance, LigneOrdonnance | MySQL | Amine |
| `medicament-service` | 8084 | Médicaments sensibles, quotas mensuels par pharmacie, ventes sur ordonnance, sanctions, prévisions | MedicamentSensible, Attribution, VenteSensible | H2 | Fedia |
| `soin-domicile-service` | 8085 | Soins à domicile : visites, plans de suivi, infirmiers des pharmacies | Visite, PlanSuivi, Infirmier | H2 | Aziz |
| `analyse-service` | 8086 | Analyses demandées, affectation au laboratoire du rendez-vous, résultats et interprétation | Analyse, ResultatAnalyse | H2 | Taha |
| `rendezvous-service` | 8087 | Créneaux selon les horaires du professionnel, rendez-vous | Creneau, RendezVous | H2 | Yazid |

### Infrastructure

| Composant | Port | Rôle |
|---|---|---|
| API Gateway | 9000 | Point d'entrée unique, routage `lb://`, vérification du jeton JWT, CORS, Swagger unifié |
| Eureka Server | 8761 | Découverte des services |
| Keycloak | 8180 | Authentification et rôles (OAuth2 / JWT) : PATIENT, MEDECIN, PHARMACIEN, LABORANTIN, ADMIN |
| RabbitMQ | 5672 (console 15672) | Exchange `medivault.events` (topic), une file durable par service consommateur |
| Config Server | 8888 | Configuration centralisée (Spring Cloud Config, profil `native`) : `config/application.yml` partagé + un fichier par service ; chaque service l'importe en `optional:configserver:` |
| notification-service | 8088 | Notifications des utilisateurs : consomme les événements de tous les services, flux temps réel (SSE) lu par le front |

---

## Communication entre microservices

- **Synchrone :** OpenFeign, services trouvés par Eureka, avec disjoncteur et méthode de repli (Resilience4j). Une communication synchrone appartient au service qui **appelle**.
- **Asynchrone :** RabbitMQ (Spring AMQP), messages JSON. Chaque service publie ses événements sur l'exchange `medivault.events` avec une clé de routage ; chaque consommateur a sa propre file durable, liée aux clés qui l'intéressent. Un événement appartient au service qui le **publie**.

| Microservice | Appelle (synchrone, OpenFeign) | Publie | Consomme |
|---|---|---|---|
| `user-service` (commun) | Keycloak Admin API (création du compte, rôle) | `UtilisateurCree`, `UtilisateurStatutModifie` | — |
| `dossier-service` | `user-service` : le médecin existe, est actif et a le rôle MEDECIN ; `rendezvous-service` : un rendez-vous CONFIRME existe entre le patient et le médecin | `ConsultationAjoutee` | `UtilisateurCree`, `RendezVousConfirme`, `RendezVousAnnule`, `OrdonnanceCreee`, `OrdonnanceStatutModifie`, `OrdonnanceAnnulee`, `ResultatDisponible`, `SoinRealise` |
| `ordonnance-service` | `dossier-service` : allergies du patient ; `rendezvous-service` : rendez-vous de la consultation ; `user-service` : nom et e-mail du patient (PDF) | `OrdonnanceCreee`, `OrdonnanceStatutModifie`, `OrdonnanceAnnulee` | `VenteSensibleEnregistree` |
| `medicament-service` | `ordonnance-service` : ordonnance par code ; `user-service` : pharmacie active, liste des pharmacies ; `dossier-service` : allergies avant une vente | `VenteSensibleEnregistree`, `SanctionPharmacie`, `QuotaBientotEpuise`, `QuotaRedistribue`, `MedicamentRetire` | `UtilisateurStatutModifie` |
| `soin-domicile-service` | `ordonnance-service` : ordonnance valide ; `medicament-service` : vente d'un médicament sensible injecté ; `user-service` : noms, téléphones et adresses (fiche de soin) | `SoinRealise`, `AlerteMesure`, `VisiteDemandee`, `InfirmierAffecte`, `PlanSuiviCree` | `MedicamentRetire` |
| `analyse-service` | `user-service` : le compte qui saisit est-il un LABORANTIN actif ? ; `dossier-service` : le laboratoire a-t-il un accès ACTIF au dossier ? | `AnalyseAffectee`, `ResultatDisponible` | `ConsultationAjoutee`, `RendezVousConfirme`, `RendezVousAnnule` |
| `rendezvous-service` | `user-service` : jours et heures de travail ; `analyse-service` : l'analyse est-elle EN_ATTENTE et au patient ? | `RendezVousConfirme`, `RendezVousAnnule`, `RendezVousReprogramme`, `RendezVousAReprogrammer`, `RendezVousReprogrammationRefusee`, `IndisponibiliteCreee`, `IndisponibiliteAnnulee`, événements de liste d'attente (`waitlist.*`) | `ConsultationAjoutee` |
| `notification-service` (commun) | `user-service` : destinataire de la notification | — | Les événements des autres services (une file par clé, file d'erreurs `notification.dlq`) |

### Événements métier

| Événement | Clé de routage | Producteur | Consommateurs | Contenu |
|---|---|---|---|---|
| `UtilisateurCree` | `utilisateur.cree` | user | dossier | utilisateurId, role, nom, prenom |
| `ConsultationAjoutee` | `consultation.ajoutee` | dossier | analyse, rendezvous | consultationId, patientId, medecinId, analysesDemandees, date |
| `RendezVousConfirme` | `rendezvous.confirme` | rendezvous | dossier, analyse | rendezVousId, patientId, professionnelId, typeProfessionnel, analyseId, date |
| `RendezVousAnnule` | `rendezvous.annule` | rendezvous | dossier, analyse | rendezVousId, patientId, professionnelId, typeProfessionnel, analyseId |
| `OrdonnanceCreee` | `ordonnance.creee` | ordonnance | dossier (journalisé seulement : l'ordonnance attend la pharmacie) | ordonnanceId, code, patientId, medecinId, dateEmission |
| `OrdonnanceStatutModifie` | `ordonnance.statut.modifie` | ordonnance | dossier (ajoute l'ordonnance au dossier quand la pharmacie la valide ou la délivre) | ordonnanceId, code, patientId, medecinId, statut, date |
| `VenteSensibleEnregistree` | `vente.sensible.enregistree` | medicament | ordonnance | ordonnanceId, medicamentId, quantite, pharmacieId, date |
| `SanctionPharmacie` | `pharmacie.sanction` | medicament | notification | pharmacie, motif |
| `QuotaBientotEpuise` | `quota.bientot.epuise` | medicament | notification | pharmacie, médicament, quota utilisé à 80 % |
| `QuotaRedistribue` | `quota.redistribue` | medicament | notification | simulationId, pharmacieId, medicamentId, ancienQuota, nouveauQuota, motif |
| `AnalyseAffectee` | `analyse.affectee` | analyse | notification | analyseId, patientId, medecinId, laboratoireId, typeAnalyse, rendezVousId, date |
| `ResultatDisponible` | `resultat.disponible` | analyse | dossier, notification | analyseId, patientId, medecinId, laboratoireId, typeAnalyse, date |
| `SoinRealise` | `soin.realise` | soin-domicile | dossier | visiteId, patientId, typeSoin, mesures, observations, date |
| `AlerteMesure` | `mesure.alerte` | soin-domicile | notification | visiteId, patientId, medecinId, tension, glycemie, seuil |
| `MedicamentRetire` | `medicament.retire` | medicament | soin-domicile | medicamentId, medicamentNom, motif, date |
| `OrdonnanceAnnulee` | `ordonnance.annulee` | ordonnance | dossier, notification | ordonnanceId, code, patientId, medecinId, motif, date |
| `UtilisateurStatutModifie` | `utilisateur.statut.modifie` | user | medicament | utilisateurId, role, actif, nom |
| `VisiteDemandee`, `InfirmierAffecte`, `PlanSuiviCree` | `visite.demandee`, `visite.infirmier.affecte`, `plan.suivi.cree` | soin-domicile | notification | visiteId ou planId, patientId, pharmacieId, typeSoin, date, adresse (+ infirmier) |
| Reprogrammation, indisponibilités, liste d'attente | `rendezvous.reprogramme`, `rendezvous.a-reprogrammer`, `rendezvous.reprogrammation-refusee`, `indisponibilite.*`, `waitlist.*` | rendezvous | notification | rendez-vous, patient, professionnel, date |

`notification-service` reçoit aussi `UtilisateurCree`, `OrdonnanceCreee`, `SoinRealise`, `RendezVousConfirme` et `RendezVousAnnule` pour prévenir les personnes concernées ; un message illisible part dans la file d'erreurs `notification.dlq`.

**Données locales alimentées par les événements :**
- `dossier-service` crée l'accès d'un professionnel au dossier à la réception de `RendezVousConfirme` et le retire avec `RendezVousAnnule` ; ordonnances, résultats et soins y sont référencés par des liens.
- `analyse-service` renseigne `laboratoireId` à la réception de `RendezVousConfirme` (rendez-vous au laboratoire) : seul ce laboratoire peut saisir le résultat.
- `ordonnance-service` envoie au patient, à la création d'une ordonnance validée, son PDF par e-mail (SMTP ; en local, boîte de test Mailpit sur http://localhost:8025). L'adresse est lue dans `user-service` ; un e-mail en échec n'empêche pas la création.
- `ordonnance-service` augmente `quantiteDelivree` de la ligne à chaque `VenteSensibleEnregistree`, puis passe l'ordonnance en `PARTIELLEMENT_DELIVREE` ou `DELIVREE`.

### En cas de panne

| Appel synchrone | Si le service appelé est indisponible |
|---|---|
| ordonnance → dossier | Ordonnance enregistrée « EN_ATTENTE_VERIFICATION », non délivrable |
| ordonnance → user | Ordonnance créée ; PDF non envoyé par e-mail (nom et adresse du patient inconnus) |
| medicament → ordonnance / user | Vente refusée (service indisponible) ; ordonnance ou compte inconnu : refus |
| soin-domicile → ordonnance / medicament | Visite non acceptée (503) ; ordonnance introuvable : 422 |
| dossier → user | Consultation refusée (503) ; compte inconnu : 403 |
| dossier → rendezvous | Consultation refusée (503) ; aucun rendez-vous confirmé : 403 |
| ordonnance → rendezvous | Ordonnance enregistrée « EN_ATTENTE_VERIFICATION » ; aucun rendez-vous pour la consultation : 409 |
| notification → user | Notification enregistrée sans les informations du destinataire |
| analyse → user | Saisie du résultat refusée (503) ; compte inconnu, non LABORANTIN ou désactivé : 403 |
| analyse → dossier | Saisie du résultat refusée (503) ; accès retiré : 403 |
| rendezvous → user | Créneaux non générés (503) |
| rendezvous → analyse | Réservation au laboratoire refusée (503) |

- **Événements :** les messages sont persistants et restent dans la file du service consommateur ; un service arrêté les traite à son redémarrage (acquittement après traitement).

Les références entre microservices se font uniquement par identifiant (par exemple `patientId`, `ordonnanceId`), sans relation directe entre les bases de données. Les identifiants des personnes sont ceux de `user-service` (ex. `patient-ahmed`, `medecin-karim`, `labo-biolab`).

---

## Contrats d'API

Tous les endpoints passent par l'API Gateway (port 9000), protégés par JWT (Keycloak) et documentés dans le Swagger unifié. Un POST réussi renvoie 201 ; les erreurs suivent le format Problem Details (RFC 9457) ; 409 signale une règle métier violée. Principaux endpoints :

| Service | Méthode | Endpoint | Description | Codes HTTP |
|---|---|---|---|---|
| user | POST | `/api/auth/login` | Connexion : jetons JWT et profil | 200, 401 |
| user | POST | `/api/auth/inscription` | Créer un compte patient | 201, 400, 409 |
| user | GET | `/api/utilisateurs/{id}` | Consulter un utilisateur | 200, 404 |
| user | GET | `/api/utilisateurs/patients` | Patients actifs (MongoDB), pour médecin, pharmacien et admin | 200, 401, 403 |
| user | GET | `/api/professionnels?type=&ville=` | Rechercher un médecin, un laboratoire, une pharmacie | 200 |
| user | GET | `/api/professionnels/{id}/disponibilites` | Jours et heures de travail | 200, 404 |
| dossier | GET | `/api/dossiers/patient/{patientId}` | Consulter un dossier | 200, 404 |
| dossier | POST | `/api/dossiers/{id}/consultations` | Ajouter une consultation (et ses analyses demandées) | 201, 400, 403 |
| dossier | GET | `/api/dossiers/patient/{patientId}/consultations/export` | Export PDF des consultations | 200 |
| dossier | GET | `/api/dossiers/patient/{patientId}/allergies` | Allergies du patient | 200, 404 |
| dossier | GET | `/api/dossiers/patients` | Tous les patients (un dossier par patient) | 200 |
| dossier | GET | `/api/dossiers/medecin/{medecinId}/patients` | Patients du médecin (consultations, accès actif) | 200 |
| dossier | GET | `/api/dossiers/patient/{patientId}/acces?professionnelId=` | Accès ACTIF du professionnel ? | 200 |
| ordonnance | POST | `/api/ordonnances` | Rédiger (contrôle des allergies) | 201, 400, 409 |
| ordonnance | GET | `/api/ordonnances/{id}` · `/code/{code}` · `/patient/{patientId}` | Consulter | 200, 404 |
| ordonnance | PATCH | `/api/ordonnances/{id}/statut?statut=` | Statut modifié par le pharmacien | 200, 404, 409 |
| ordonnance | GET | `/api/ordonnances/{id}/pdf` | PDF de l'ordonnance (le même que celui envoyé au patient par e-mail à la création) | 200, 404 |
| medicament | GET / POST | `/api/medicaments-sensibles` | Catalogue des médicaments sensibles | 200, 201, 400 |
| medicament | GET / POST | `/api/attributions` | Quotas mensuels par pharmacie | 200, 201, 400, 409 |
| medicament | POST | `/api/ventes` | Vente sur ordonnance (contrôle ordonnance, pharmacie et quota) | 201, 400, 409, 503 |
| medicament | GET | `/api/previsions` · `/api/risques` · `/api/tentatives-refusees` | Pilotage | 200 |
| soin-domicile | POST | `/api/visites` | Demander un soin à domicile | 201, 400, 422, 503 |
| soin-domicile | PATCH | `/api/visites/{id}/accepter` · `/rapport` · `/annuler` | Cycle de vie d'une visite | 200, 403, 409 |
| soin-domicile | GET / POST | `/api/plans` · `/api/infirmiers` | Plans de suivi, infirmiers | 200, 201 |
| analyse | GET | `/api/analyses?statut=&laboratoireId=` | Analyses (filtres facultatifs) | 200 |
| analyse | GET | `/api/analyses/{id}` · `/patient/{patientId}` | Détail, analyses d'un patient | 200, 404 |
| analyse | POST | `/api/analyses/{id}/resultats` | Saisir un résultat | 201, 400, 403, 409, 503 |
| rendezvous | POST | `/api/creneaux/generer?professionnelId=` | Générer les créneaux d'un professionnel | 201, 404, 503 |
| rendezvous | GET | `/api/creneaux?professionnelId=&date=` | Créneaux | 200 |
| rendezvous | POST | `/api/rendezvous` | Prendre un rendez-vous (au laboratoire : `analyseId` obligatoire) | 201, 400, 403, 404, 409, 503 |
| rendezvous | PUT | `/api/rendezvous/{id}/annuler` | Annuler (statut ANNULE) | 200, 404, 409 |

La liste complète est dans le Swagger unifié : http://localhost:9000/swagger-ui.html

---

## Technologies

| Domaine | Technologies |
|---|---|
| Back-end | Java 17, Spring Boot 3.5 (Eureka et Gateway : Spring Boot 4), Spring Data JPA, Spring Data MongoDB |
| Spring Cloud | Gateway (WebFlux), Eureka, OpenFeign, Config Server |
| Messagerie | RabbitMQ (Spring AMQP) |
| Résilience | Resilience4j |
| Sécurité | Keycloak (OAuth2 / JWT), Spring Security (Gateway, user-service) |
| Front-end | Angular 20, Tailwind CSS |
| Bases de données | MySQL, H2 (fichier), MongoDB |
| Déploiement | Docker, Docker Compose, GitHub Actions (CI/CD), GitHub Container Registry |
| Documentation des API | Swagger / OpenAPI (springdoc), Postman |
| Gestion de projet | GitHub, Trello |

---

## Structure du dépôt

```
medivault-4dasi4-keystone/
├── Backend/
│   ├── eureka-server/ · config-server/ · api-gateway/
│   ├── user-service/ · dossier-service/ · ordonnance-service/
│   ├── medicament-service/ · soin-domicile-service/
│   ├── analyse-service/ · rendezvous-service/
│   └── notification-service/
├── Frontend/medivault-frontend/   # application Angular (une page par module)
├── Documentation/
│   ├── Presentation/              # support de présentation
│   ├── Diagrams/                  # cas d'utilisation, classes, architecture, communication
│   └── MediVault_Dossier_Technique.docx
├── .github/workflows/ci-cd.yml    # CI/CD GitHub Actions
├── docker-compose.yml             # infrastructure + profil « app » (toute l'application)
├── .gitignore
└── README.md
```

---

## Lancement du projet

### Prérequis

- **Docker Desktop** (suffit pour tout lancer : aucun Java, Maven ni Node n'est nécessaire)
- Pour développer un service : Java 17, Maven, Node.js 22 et Angular CLI

> **Port 9000** : c'est le port de la Gateway, toujours. S'il est déjà pris par un autre programme
> (par exemple un conteneur ClickHouse), l'arrêter d'abord : `docker ps` puis `docker stop <nom>`.

### 1. Tout lancer avec Docker (recommandé)

```bash
git clone https://github.com/fedia-ltf/medivault-4dasi4-keystone.git
cd medivault-4dasi4-keystone
docker compose --profile app up -d --build
```

Le premier lancement construit les images (quelques minutes). Ensuite, en 1 à 2 minutes, tout est prêt :

| Quoi | Adresse |
|---|---|
| **Application (front Angular)** | http://localhost:4200 |
| **API Gateway** (seule porte d'entrée de l'API) | http://localhost:9000/api/... |
| **Swagger unifié** (les 8 services) | http://localhost:9000/swagger-ui.html |
| Config Server (configuration d'un service) | http://localhost:8888/analyse-service/default |
| Eureka (services inscrits) | http://localhost:8761 |
| RabbitMQ (files et messages) | http://localhost:15672 (`guest` / `guest`) |
| Keycloak (comptes et rôles) | http://localhost:8180 (`admin` / `admin`, realm `medivault`) |
| Mailpit (e-mails « mot de passe oublié ») | http://localhost:8025 |

Commandes utiles :

```bash
docker compose --profile app ps                 # état de chaque conteneur
docker compose --profile app logs -f gateway    # journaux d'un service
docker compose --profile app down               # tout arrêter (les données restent)
docker compose --profile app down -v            # tout arrêter ET effacer les données
```

**Comptes de démonstration** (mot de passe de tous : `Medivault2026!`, développement seulement) :
`admin@medivault.tn` (ADMIN), `karim.trabelsi@medivault.tn` (MEDECIN), `ahmed.benali@medivault.tn` (PATIENT),
`contact@biolab.tn` (LABORANTIN), `pharmacie.centrale@medivault.tn` (PHARMACIEN).

### 2. Lancer les services un par un (développement)

```bash
docker compose up -d        # seulement l'infrastructure : MySQL, MongoDB, Keycloak, Mailpit
docker compose up -d rabbitmq   # RabbitMQ dans Docker, seulement s'il n'est pas déjà installé sur le poste
```

Puis, dans cet ordre (IntelliJ ou `mvn spring-boot:run` dans chaque dossier de `Backend/`) :
`eureka-server` → `config-server` → `user-service` (profil `keycloak`) → `dossier-service` → `ordonnance-service` → `medicament-service`
→ `soin-domicile-service` → `analyse-service` → `rendezvous-service` → `notification-service` → `api-gateway`, et enfin le front :

```bash
cd Frontend/medivault-frontend
npm install
npm start                   # http://localhost:4200 (proxy /api → Gateway 9000)
```

### Sécurité

- Le front, Postman et Swagger passent **uniquement par la Gateway (9000)**.
- La Gateway exige un **jeton JWT Keycloak** (`Authorization: Bearer ...`) pour tout `/api/**`, sauf `/api/auth/**`
  (connexion, inscription, mot de passe oublié). Jeton : `POST http://localhost:9000/api/auth/login`
  avec `{"email": "...", "motDePasse": "..."}` → `accessToken`.
- Les microservices s'appellent entre eux directement : OpenFeign (trouvés par Eureka) et RabbitMQ.
- Dans Swagger : bouton **Authorize**, coller le jeton, puis « Try it out » (les requêtes passent par la Gateway).

### Voir les données de chaque base

| Service | Base | Comment la voir |
|---|---|---|
| user-service | MongoDB `user_db` | http://localhost:8090 (mongo-express) ou MongoDB Compass sur `mongodb://localhost:27017` |
| dossier-service | MySQL `dossier_db` | MySQL Workbench sur `localhost:3306`, utilisateur `root`, sans mot de passe |
| ordonnance-service | MySQL `ordonnance_db` | idem, ou `docker compose exec mysql mysql -uroot` |
| medicament-service | H2 fichier | http://localhost:8084/h2-console |
| soin-domicile-service | H2 fichier | http://localhost:8085/h2-console |
| analyse-service | H2 fichier | http://localhost:8086/h2-console |
| rendezvous-service | H2 fichier | http://localhost:8087/h2-console |
| Keycloak | comptes et rôles | http://localhost:8180 → realm `medivault` → Users |
| RabbitMQ | messages | http://localhost:15672 → Queues |

Consoles H2 : utilisateur `sa`, mot de passe vide, et l'URL JDBC suivante :

| Service | Avec Docker | Lancé un par un |
|---|---|---|
| medicament | `jdbc:h2:file:/app/data/medicament_db` | `jdbc:h2:file:./data/medicament_db` |
| soin-domicile | `jdbc:h2:file:./soin-domicile-data/soin_domicile_db` | idem |
| analyse | `jdbc:h2:file:./analyse-data/analyse_db` | idem |
| rendezvous | `jdbc:h2:file:./rendezvous-data/rendezvous_db` | idem |

### Postman

Les collections sont dans `Backend/<service>/postman/`. Elles passent par la Gateway (`{{gateway}}` = http://localhost:9000)
et commencent par la connexion Keycloak, qui garde le jeton pour les requêtes suivantes : **Run collection**.

---

## CI/CD

Le pipeline GitHub Actions [`.github/workflows/ci-cd.yml`](.github/workflows/ci-cd.yml) s'exécute à chaque Pull Request vers `main`, à chaque push sur `main` et à la demande (onglet **Actions** → *Run workflow*).

| Étape | Quand | Ce qui est fait |
|---|---|---|
| **CI · Backend** | PR et push sur `main` | `mvn verify` (build + tests) des 11 projets back-end (dont `config-server`), en parallèle ; MongoDB et RabbitMQ sont fournis au besoin |
| **CI · Frontend** | PR et push sur `main` | `npm ci`, tests Karma (Chrome headless), `ng build --configuration production` |
| **CD · Images Docker** | push sur `main` seulement, si toute la CI est verte | build des 12 images (Dockerfiles du dépôt) et publication sur GitHub Container Registry |

Images publiées (tags `latest` et `sha-<commit>`) : `ghcr.io/fedia-ltf/medivault-<service>`, avec `<service>` parmi `eureka-server`, `config-server`, `api-gateway`, `user-service`, `dossier-service`, `ordonnance-service`, `medicament-service`, `soin-domicile-service`, `analyse-service`, `rendezvous-service`, `notification-service` et `frontend`.

```bash
docker pull ghcr.io/fedia-ltf/medivault-user-service:latest
```

Aucun secret n'est à configurer : la publication utilise le `GITHUB_TOKEN` du workflow. Les images sont privées à leur création ; pour les rendre publiques : onglet **Packages** de l'organisation → image → *Package settings* → *Change visibility*.

## Documentation

- [Dossier technique (Word)](Documentation/MediVault_Dossier_Technique.docx)
- [Présentation — Soutenance finale](Documentation/Presentation/MediVault_Soutenance.pdf) ([version animée HTML](Documentation/Presentation/MediVault_Soutenance.html))
- [Présentation — Validation 1](Documentation/Presentation/MediVault_Presentation.pdf)
- [Architecture détaillée](Documentation/Diagrams/architecture-detaillee.png)
- [Diagramme de cas d'utilisation](Documentation/Diagrams/cas-utilisation.png)
- [Diagramme de classes](Documentation/Diagrams/diagramme-classes.png)
- [Diagramme de communication](Documentation/Diagrams/diagramme-communication.png)
- Suivi des tâches du `medicament-service` : [tableau Trello](https://trello.com/invite/b/6af09c9d4ad53053d4a7099f/ATTIffcc29e2492b3902ac012ac4fe605578E75BCE33/medivault-medicament-service-fedia) ([capture](Documentation/Diagrams/trello-medicament-service.jpg))

---

## Équipe

**Équipe Keystone — 4DAS_I4**

| Membre | Gestion | Microservice | Partie commune |
|---|---|---|---|
| Eya | Dossier médical | `dossier-service` | Keycloak (realm, rôles) et intégration Admin API |
| Amine | Ordonnances | `ordonnance-service` | RabbitMQ (exchange, clés de routage, format des événements) |
| Fedia | Médicaments | `medicament-service` | Dépôt Git, README et diagrammes |
| Aziz | Soins à domicile | `soin-domicile-service` | API Gateway, Eureka, Config Server, modèle MongoDB du user-service |
| Taha | Analyses | `analyse-service` | Socle Angular, Docker Compose, notifications temps réel |
| Yazid | Rendez-vous | `rendezvous-service` | Présentation et suivi des tâches |

Chaque membre réalise la partie back-end et front-end de sa gestion et effectue des commits réguliers dans son propre microservice. Le suivi des tâches se fait sur le [tableau Trello](https://trello.com/b/F1iDFLDE/medivault) (une carte par tâche, un responsable, une échéance).
