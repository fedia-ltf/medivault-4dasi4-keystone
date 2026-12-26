package tn.esprit.medivault.notification.enums;

/**
 * Statut de livraison indépendant par canal (WEB, EMAIL, WHATSAPP).
 * - PENDING : en attente d'envoi.
 * - SENT : transmis avec succès au fournisseur / flux du canal.
 * - FAILED : échec d'envoi (peut être relancé automatiquement si tentatives &lt; maxTentatives).
 * - DISABLED : désactivé par préférence utilisateur, consentement ou politique événement.
 * - NON_APPLICABLE : canal sans objet pour cette notification (ex. broadcast virtuel ADMIN).
 */
public enum StatutLivraison {
    PENDING,
    SENT,
    FAILED,
    DISABLED,
    NON_APPLICABLE
}
