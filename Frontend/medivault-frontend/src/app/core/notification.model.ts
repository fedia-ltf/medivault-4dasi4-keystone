import { Role } from './auth.service';

export type CategorieNotification =
  | 'RENDEZVOUS'
  | 'WAITLIST'
  | 'DISPONIBILITE'
  | 'ANALYSE'
  | 'ORDONNANCE'
  | 'SOIN_DOMICILE'
  | 'MEDICAMENT'
  | 'COMPTE';

export type PrioriteNotification = 'NORMALE' | 'HAUTE' | 'CRITIQUE';

export type StatutEnvoiEmail = 'NON_CONFIGURE' | 'ENVOYE' | 'ECHEC' | 'NON_APPLICABLE';

export type CanalNotification = 'WEB' | 'EMAIL' | 'WHATSAPP';

export type StatutLivraison = 'PENDING' | 'SENT' | 'FAILED' | 'DISABLED' | 'NON_APPLICABLE';

export interface LivraisonNotificationDto {
  id: number;
  notificationId: number;
  canal: CanalNotification;
  destinataireCible: string | null;
  statut: StatutLivraison;
  fournisseur: string | null;
  tentatives: number;
  maxTentatives: number;
  prochaineTentative: string | null;
  dateDerniereTentative: string | null;
  dateEnvoi: string | null;
  derniereErreur: string | null;
}

export interface PreferenceNotificationDto {
  id: number | null;
  utilisateurId: string;
  typeEvenement: string;
  webActif: boolean;
  emailActif: boolean;
  whatsappActif: boolean;
  consentementWhatsapp: boolean;
  dateMiseAJour: string | null;
}

export interface NotificationDto {
  id: number;
  destinataireId: string;
  destinataireRole: string | null;
  categorie: CategorieNotification;
  typeEvenement: string;
  serviceSource: string;
  titre: string;
  message: string;
  priorite: PrioriteNotification;
  lue: boolean;
  dateCreation: string;
  dateLecture: string | null;
  referenceType: string | null;
  referenceId: string | null;
  eventId: string | null;
  statutEmail: StatutEnvoiEmail;
  statutWeb?: StatutLivraison;
  statutEmailCanal?: StatutLivraison;
  statutWhatsapp?: StatutLivraison;
}

export interface NotificationStatsDto {
  destinataireId: string;
  total: number;
  nonLues: number;
  critiquesNonLues: number;
}

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
}

export interface CategorieMeta {
  code: CategorieNotification;
  label: string;
  icon: string;
  badgeClass: string;
  route: string;
}

export const CATEGORIES_META: Record<CategorieNotification, CategorieMeta> = {
  RENDEZVOUS: {
    code: 'RENDEZVOUS',
    label: 'Rendez-vous',
    icon: 'calendar',
    badgeClass: 'bg-sky-50 text-sky-700',
    route: '/app/rendez-vous'
  },
  WAITLIST: {
    code: 'WAITLIST',
    label: 'Liste d’attente',
    icon: 'clock',
    badgeClass: 'bg-indigo-50 text-indigo-700',
    route: '/app/rendez-vous'
  },
  DISPONIBILITE: {
    code: 'DISPONIBILITE',
    label: 'Disponibilités',
    icon: 'calendar',
    badgeClass: 'bg-amber-50 text-amber-800',
    route: '/app/rendez-vous'
  },
  ANALYSE: {
    code: 'ANALYSE',
    label: 'Analyses',
    icon: 'flask',
    badgeClass: 'bg-violet-50 text-violet-700',
    route: '/app/analyses'
  },
  ORDONNANCE: {
    code: 'ORDONNANCE',
    label: 'Ordonnances',
    icon: 'clipboard',
    badgeClass: 'bg-emerald-50 text-emerald-700',
    route: '/app/ordonnances'
  },
  SOIN_DOMICILE: {
    code: 'SOIN_DOMICILE',
    label: 'Soin à domicile',
    icon: 'cross',
    badgeClass: 'bg-teal-50 text-teal-700',
    route: '/app/soin-domicile'
  },
  MEDICAMENT: {
    code: 'MEDICAMENT',
    label: 'Médicaments',
    icon: 'pill',
    badgeClass: 'bg-rose-50 text-rose-700',
    route: '/app/medicaments'
  },
  COMPTE: {
    code: 'COMPTE',
    label: 'Compte & sécurité',
    icon: 'shield-check',
    badgeClass: 'bg-ink-100 text-ink-700',
    route: '/app/dashboard'
  }
};

export const CATEGORIES_PAR_ROLE: Record<Role, CategorieNotification[]> = {
  PATIENT: ['RENDEZVOUS', 'WAITLIST', 'DISPONIBILITE', 'ANALYSE', 'ORDONNANCE', 'SOIN_DOMICILE', 'COMPTE'],
  MEDECIN: ['RENDEZVOUS', 'DISPONIBILITE', 'ANALYSE', 'ORDONNANCE', 'SOIN_DOMICILE', 'COMPTE'],
  LABORANTIN: ['ANALYSE', 'RENDEZVOUS', 'WAITLIST', 'DISPONIBILITE', 'COMPTE'],
  PHARMACIEN: ['MEDICAMENT', 'ORDONNANCE', 'SOIN_DOMICILE', 'COMPTE'],
  ADMIN: ['RENDEZVOUS', 'WAITLIST', 'DISPONIBILITE', 'ANALYSE', 'ORDONNANCE', 'SOIN_DOMICILE', 'MEDICAMENT', 'COMPTE']
};
