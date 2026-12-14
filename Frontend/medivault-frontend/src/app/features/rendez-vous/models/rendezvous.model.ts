// Modèles de données du rendezvous-service (correspond aux DTOs Spring Boot)

export interface Creneau {
  id: number;
  professionnelId: string;
  typeProfessionnel: 'MEDECIN' | 'LABORANTIN';
  dateDebut: string;
  dateFin: string;
  libre: boolean;
  bloque?: boolean;
  bloqueParIndisponibiliteId?: number | null;
}

export type StatutRdv = 'CONFIRME' | 'ANNULE' | 'TERMINE' | 'A_REPROGRAMMER' | 'REPROGRAMME';

export interface RendezVous {
  id: number;
  patientId: string;
  motif: string;
  description?: string | null;
  statut: StatutRdv;
  analyseId: number | null;
  creneauId: number;
  professionnelId: string;
  typeProfessionnel: 'MEDECIN' | 'LABORANTIN';
  dateDebut: string;
  dateFin: string;
  indisponibiliteId?: number | null;
  reprogrammeDepuisId?: number | null;
  nouveauRendezVousId?: number | null;
  reprogrammationRefusee?: boolean;
  dateReprogrammation?: string | null;
}

export interface RendezVousRequest {
  creneauId: number;
  patientId: string;
  motif: string;
  analyseId?: number | null;
}

export interface CreneauRequest {
  professionnelId?: string;
  typeProfessionnel?: 'MEDECIN' | 'LABORANTIN';
  dateDebut: string;
  dateFin: string;
}

export interface ProfessionnelOption {
  id: string;
  nom: string;
  type: 'MEDECIN' | 'LABORANTIN';
  etablissement?: string;
  ville?: string;
}

export type StatutDemandeAttente =
  | 'EN_ATTENTE'
  | 'PROPOSE'
  | 'ACCEPTEE'
  | 'REFUSEE'
  | 'EXPIREE'
  | 'ANNULEE'
  | 'TERMINEE';

export type PreferenceMoment = 'INDIFFERENT' | 'MATIN' | 'APRES_MIDI';

export type JourSemaine = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY';

export interface PropositionAttente {
  id: number;
  demandeAttenteId: number;
  creneauId: number;
  patientId: string;
  professionnelId: string;
  dateDebutCreneau: string;
  dateFinCreneau: string;
  dateProposition: string;
  dateExpiration: string;
  dateReponse?: string | null;
  statut: StatutDemandeAttente;
}

export interface DemandeAttente {
  id: number;
  patientId: string;
  professionnelId: string;
  typeProfessionnel: 'MEDECIN' | 'LABORANTIN';
  dateDebutSouhaitee: string;
  dateFinSouhaitee: string;
  joursPreferes: JourSemaine[];
  heureDebut: string;
  heureFin: string;
  preferenceMoment: PreferenceMoment;
  motif: string;
  description?: string | null;
  analyseId?: number | null;
  dateInscription: string;
  statut: StatutDemandeAttente;
  creneauProposeId?: number | null;
  propositionActiveId?: number | null;
  dateExpirationProposition?: string | null;
  rendezVousConfirmeId?: number | null;
  propositionActive?: PropositionAttente | null;
  propositions: PropositionAttente[];
}

export interface DemandeAttenteRequest {
  patientId: string;
  professionnelId: string;
  typeProfessionnel: 'MEDECIN' | 'LABORANTIN';
  dateDebutSouhaitee: string;
  dateFinSouhaitee: string;
  joursPreferes: JourSemaine[];
  heureDebut: string;
  heureFin: string;
  preferenceMoment: PreferenceMoment;
  motif: string;
  description?: string;
  analyseId?: number | null;
}

export interface NotificationAttente {
  id: number;
  patientId: string;
  demandeAttenteId: number;
  propositionId?: number | null;
  creneauId?: number | null;
  type: string;
  titre: string;
  message: string;
  dateCreation: string;
  dateExpiration?: string | null;
  lue: boolean;
}

export interface CreneauIndisponible {
  professionnelId: string;
  typeProfessionnel: 'MEDECIN' | 'LABORANTIN';
  date: string;
  dateDebut: string;
  dateFin: string;
  raison: 'OCCUPE' | 'NON_OUVERT' | string;
}

export type StatutIndisponibilite = 'ACTIVE' | 'ANNULEE' | 'TERMINEE';

export interface Indisponibilite {
  id: number;
  professionnelId: string;
  typeProfessionnel: 'MEDECIN' | 'LABORANTIN';
  dateDebut: string;
  dateFin: string;
  motif: string;
  dateCreation: string;
  statut: StatutIndisponibilite;
  nombreCreneauxBloques: number;
  nombreRendezVousImpactes: number;
  rendezVousImpactes: RendezVous[];
}

export interface IndisponibiliteRequest {
  professionnelId: string;
  typeProfessionnel: 'MEDECIN' | 'LABORANTIN';
  dateDebut: string;
  dateFin: string;
  motif: string;
  confirmerImpact?: boolean;
}
