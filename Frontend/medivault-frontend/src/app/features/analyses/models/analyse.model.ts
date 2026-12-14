// Modèle du module Analyses : mêmes champs que les DTO d'analyse-service (port 8086)

export type StatutAnalyse = 'EN_ATTENTE' | 'EN_COURS' | 'TERMINEE';
export type Interpretation = 'NORMAL' | 'BAS' | 'ELEVE';

/** Une ligne de résultat (GET /api/analyses/...) */
export interface Resultat {
  id: number;
  parametre: string;
  valeur: number;
  unite: string;
  valeurReference: string;      // ex. "0,70–1,10"
  interpretation: Interpretation;
}

/** Une analyse (AnalyseResponse) */
export interface Analyse {
  id: number;
  consultationId: number;
  patientId: string;
  medecinId: string;
  laboratoireId: string | null;
  typeAnalyse: string;
  statut: StatutAnalyse;
  dateDemande: string;
  dateResultat: string | null;
  resultats: Resultat[];
}

/** Une ligne saisie par le laboratoire (LigneResultatRequest) */
export interface LigneResultat {
  parametre: string;
  valeur: number | null;
  unite: string;
  referenceMin: number | null;
  referenceMax: number | null;
}

/** Corps de POST /api/analyses/{id}/resultats (ResultatRequest) */
export interface ResultatRequest {
  laboratoireId: string;
  resultats: LigneResultat[];
}

/** Libellé et couleurs de chaque statut (pastilles) */
export const STATUTS: Record<StatutAnalyse, { libelle: string; classe: string; icone: string }> = {
  EN_ATTENTE: { libelle: 'En attente', classe: 'bg-amber-50 text-amber-700', icone: 'clock' },
  EN_COURS: { libelle: 'Au laboratoire', classe: 'bg-aqua-50 text-aqua-700', icone: 'flask' },
  TERMINEE: { libelle: 'Résultat disponible', classe: 'bg-emerald-50 text-emerald-700', icone: 'check' }
};

/** Libellé et couleurs de chaque interprétation */
export const INTERPRETATIONS: Record<Interpretation, { libelle: string; classe: string; barre: string }> = {
  NORMAL: { libelle: 'Normal', classe: 'bg-emerald-50 text-emerald-700', barre: 'bg-emerald-500' },
  BAS: { libelle: 'Bas', classe: 'bg-sky-50 text-sky-700', barre: 'bg-sky-500' },
  ELEVE: { libelle: 'Élevé', classe: 'bg-rose-50 text-rose-700', barre: 'bg-rose-500' }
};

/** Même calcul que InterpretationCalculator côté serveur : aperçu pendant la saisie */
export function interpreter(l: LigneResultat): Interpretation | null {
  if (l.valeur == null || l.referenceMin == null || l.referenceMax == null) return null;
  if (l.valeur < l.referenceMin) return 'BAS';
  if (l.valeur > l.referenceMax) return 'ELEVE';
  return 'NORMAL';
}

/** Nombre de résultats hors des valeurs de référence */
export function anomalies(a: Analyse): number {
  return a.resultats.filter(r => r.interpretation !== 'NORMAL').length;
}

/** Une ligne vide pour le formulaire du laboratoire */
export function ligneVide(): LigneResultat {
  return { parametre: '', valeur: null, unite: '', referenceMin: null, referenceMax: null };
}

/** Identifiant lisible : patient-ahmed → Ahmed, labo-biolab → Biolab */
export function nomCourt(id: string | null): string {
  if (!id) return '—';
  const partie = id.includes('-') ? id.slice(id.indexOf('-') + 1) : id;
  return partie.charAt(0).toUpperCase() + partie.slice(1);
}

/**
 * Position (en %) de la valeur sur une jauge où la zone normale occupe le tiers central.
 * valeurReference est au format du serveur : "0,70–1,10".
 */
export function positionJauge(r: Resultat): number | null {
  const bornes = r.valeurReference.split('–').map(b => Number(b.replace(',', '.')));
  if (bornes.length !== 2 || bornes.some(b => Number.isNaN(b)) || bornes[1] <= bornes[0]) return null;
  const [min, max] = bornes;
  const position = 100 / 3 + ((r.valeur - min) / (max - min)) * (100 / 3);
  return Math.min(97, Math.max(3, position));
}
