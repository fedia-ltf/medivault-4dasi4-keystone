import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

// Règles de saisie communes au front. Les MÊMES règles sont vérifiées par les services (Bean Validation),
// pour qu'un appel Postman ne puisse pas les contourner.
export const REGEX = {
  /** nom@domaine.extension (ex. ahmed@gmail.com, contact@medivault.tn) */
  email: /^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/,
  /** lettres (accents compris), avec espace, tiret ou apostrophe entre deux mots : « Ben Ali », « Jean-Marc » */
  lettres: /^\p{L}+([ '-]\p{L}+)*$/u,
  /** au moins une lettre quelque part (« Xanax 0,5 mg » oui, « 1234 » non) */
  contientLettre: /\p{L}/u,
  /** 8 à 15 chiffres, espaces permis, « + » permis au début */
  telephone: /^\+?[0-9 ]{8,15}$/,
  /** code d'une ordonnance d'ordonnance-service : ORD-année-numéro (ex. ORD-2026-0001) */
  codeOrdonnance: /^ORD-\d{4}-\d{4}$/i
};

export interface RegleSaisie { texte: string; ok: (v: string) => boolean; }

/** Les 5 critères d'un mot de passe (affichés en direct, chacun devient vert quand il est respecté) */
export const REGLES_MOT_DE_PASSE: RegleSaisie[] = [
  { texte: 'Au moins 8 caractères', ok: v => v.length >= 8 },
  { texte: 'Une lettre majuscule (A-Z)', ok: v => /[A-Z]/.test(v) },
  { texte: 'Une lettre minuscule (a-z)', ok: v => /[a-z]/.test(v) },
  { texte: 'Un chiffre (0-9)', ok: v => /\d/.test(v) },
  { texte: 'Un caractère spécial (! @ # $ % …)', ok: v => /[^A-Za-z0-9]/.test(v) }
];

export const motDePasseValide = (v: string) => v.length <= 72 && REGLES_MOT_DE_PASSE.every(r => r.ok(v));
export const nomValide = (v: string) => v.trim().length >= 2 && v.trim().length <= 60 && REGEX.lettres.test(v.trim());
export const emailValide = (v: string) => REGEX.email.test(v.trim());

/** Validateur de formulaire réactif : teste le texte sans les espaces autour ; un champ vide est laissé à « required » */
export function format(re: RegExp, cle: string): ValidatorFn {
  return (c: AbstractControl): ValidationErrors | null => {
    const v = (c.value ?? '').toString().trim();
    return !v || re.test(v) ? null : { [cle]: true };
  };
}
