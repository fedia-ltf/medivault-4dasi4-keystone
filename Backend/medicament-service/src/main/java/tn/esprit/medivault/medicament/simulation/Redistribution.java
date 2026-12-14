package tn.esprit.medivault.medicament.simulation;

import java.util.List;

// LE CALCUL DU SIMULATEUR, pour UN médicament : fonctions pures (mêmes entrées = mêmes sorties), testées seules.
//
//  1. Demande prévue d'une pharmacie d'ici la fin du mois :
//       vendu + rythme × jours restants   (rythme = vendu / jours écoulés, comme la prévision d'épuisement)
//     sans vente encore : on suppose qu'elle utilisera son quota (pas assez d'historique pour dire mieux).
//  2. Redistribution, en bougeant le moins de boîtes possible :
//       - on ne descend jamais sous ce qui est déjà vendu ;
//       - si le stock national baisse, on retire d'abord le surplus (quota > demande), puis un peu à tout le monde ;
//       - on prend le surplus de ceux qui en ont trop pour le donner à ceux qui vont manquer ;
//       - une pharmacie fermée garde seulement ce qu'elle a vendu, le reste va aux pharmacies ouvertes.
//     Le total des quotas proposés est toujours égal au stock disponible (aucune boîte inventée ou perdue).
public final class Redistribution {

    private Redistribution() {
    }

    /** Une pharmacie pour ce médicament : quota actuel, déjà vendu, demande prévue, fermée ou non. */
    public record Entree(int quota, int vendu, int demande, boolean fermee) {
    }

    /** Demande prévue jusqu'à la fin du mois. hausse = pourcentage appliqué à la demande à venir (0 = aucune). */
    public static int demandePrevue(int quota, int vendu, int jourDuMois, int joursDansLeMois, int hausse) {
        int futur;
        if (vendu <= 0) {
            futur = Math.max(0, quota);
        } else {
            double rythme = vendu / (double) Math.max(1, jourDuMois);
            futur = (int) Math.ceil(rythme * Math.max(0, joursDansLeMois - jourDuMois));
        }
        return vendu + (int) Math.ceil(futur * (1 + hausse / 100.0));
    }

    /**
     * Quotas proposés (même ordre que les entrées). stock = total des boîtes disponibles pour ce médicament
     * (le total actuel, ou moins en cas de baisse du stock).
     */
    public static int[] redistribuer(List<Entree> entrees, int stock) {
        int n = entrees.size();
        int[] propose = new int[n];
        int[] besoin = new int[n];
        int totalVendu = 0;
        int totalActuel = 0;
        for (int i = 0; i < n; i++) {
            Entree e = entrees.get(i);
            propose[i] = Math.max(e.quota(), e.vendu());
            besoin[i] = e.fermee() ? e.vendu() : Math.max(e.demande(), e.vendu());
            totalVendu += e.vendu();
            totalActuel += propose[i];
        }
        // On ne peut pas reprendre des boîtes déjà vendues
        int disponible = Math.max(stock, totalVendu);

        // Stock en baisse : on retire d'abord le surplus, puis sur ce qui reste à vendre chez tout le monde
        int aRetirer = totalActuel - disponible;
        if (aRetirer > 0) {
            int[] surplus = new int[n];
            for (int i = 0; i < n; i++) surplus[i] = Math.max(0, propose[i] - besoin[i]);
            aRetirer -= retirer(propose, surplus, aRetirer);
            if (aRetirer > 0) {
                int[] marge = new int[n];
                for (int i = 0; i < n; i++) marge[i] = propose[i] - entrees.get(i).vendu();
                retirer(propose, marge, aRetirer);
            }
        } else if (aRetirer < 0) {
            // Stock en hausse (cas rare) : les boîtes en plus vont d'abord à ceux qui vont manquer
            int[] manque = new int[n];
            for (int i = 0; i < n; i++) manque[i] = Math.max(0, besoin[i] - propose[i]);
            int donne = ajouter(propose, manque, -aRetirer);
            if (donne < -aRetirer) {
                int[] poids = new int[n];
                for (int i = 0; i < n; i++) poids[i] = entrees.get(i).fermee() ? 0 : Math.max(1, besoin[i]);
                ajouter(propose, poids, -aRetirer - donne);
            }
        }

        // Transfert : surplus des uns -> manque des autres
        int[] surplus = new int[n];
        int[] manque = new int[n];
        int totalSurplus = 0;
        int totalManque = 0;
        for (int i = 0; i < n; i++) {
            surplus[i] = Math.max(0, propose[i] - besoin[i]);
            manque[i] = Math.max(0, besoin[i] - propose[i]);
            totalSurplus += surplus[i];
            totalManque += manque[i];
        }
        int transfert = Math.min(totalSurplus, totalManque);
        if (transfert > 0) {
            retirer(propose, surplus, transfert);
            ajouter(propose, manque, transfert);
        }

        // Une pharmacie fermée garde seulement ce qu'elle a vendu : ses boîtes restantes vont aux pharmacies ouvertes
        int[] resteFermees = new int[n];
        int[] poidsOuvertes = new int[n];
        int totalFermees = 0;
        boolean ouverte = false;
        for (int i = 0; i < n; i++) {
            if (entrees.get(i).fermee()) {
                resteFermees[i] = propose[i] - entrees.get(i).vendu();
                totalFermees += resteFermees[i];
            } else {
                poidsOuvertes[i] = Math.max(1, besoin[i]);
                ouverte = true;
            }
        }
        if (totalFermees > 0 && ouverte) {
            retirer(propose, resteFermees, totalFermees);
            ajouterSansPlafond(propose, poidsOuvertes, totalFermees);
        }
        return propose;
    }

    // Retire « quantite » boîtes, au prorata des poids (sans dépasser le poids de chacun). Renvoie le nombre retiré.
    private static int retirer(int[] valeurs, int[] poids, int quantite) {
        int[] parts = repartir(poids, quantite);
        int total = 0;
        for (int i = 0; i < valeurs.length; i++) {
            valeurs[i] -= parts[i];
            total += parts[i];
        }
        return total;
    }

    private static int ajouter(int[] valeurs, int[] poids, int quantite) {
        int[] parts = repartir(poids, quantite);
        int total = 0;
        for (int i = 0; i < valeurs.length; i++) {
            valeurs[i] += parts[i];
            total += parts[i];
        }
        return total;
    }

    // Ajoute exactement « quantite » boîtes au prorata des poids (les poids ne sont pas des plafonds)
    private static void ajouterSansPlafond(int[] valeurs, int[] poids, int quantite) {
        int[] parts = partager(poids, quantite);
        for (int i = 0; i < valeurs.length; i++) valeurs[i] += parts[i];
    }

    /** Partage exactement « quantite » au prorata des poids (plus fort reste) ; un poids nul ne reçoit rien. */
    public static int[] partager(int[] poids, int quantite) {
        int n = poids.length;
        int[] parts = new int[n];
        long somme = 0;
        for (int p : poids) somme += Math.max(0, p);
        if (somme == 0 || quantite <= 0) return parts;
        double[] restes = new double[n];
        int distribue = 0;
        for (int i = 0; i < n; i++) {
            double exact = Math.max(0, poids[i]) * (double) quantite / somme;
            parts[i] = (int) Math.floor(exact);
            restes[i] = poids[i] <= 0 ? -1 : exact - parts[i];
            distribue += parts[i];
        }
        while (distribue < quantite) {
            int meilleur = 0;
            for (int i = 1; i < n; i++) if (restes[i] > restes[meilleur]) meilleur = i;
            parts[meilleur]++;
            restes[meilleur] = -1;
            distribue++;
        }
        return parts;
    }

    /**
     * Partage « quantite » au prorata des poids, en entiers, sans dépasser le poids de chacun quand la somme
     * des poids suffit (méthode du plus fort reste : la somme des parts vaut exactement min(quantite, somme des poids)
     * quand les poids sont des plafonds).
     */
    static int[] repartir(int[] poids, int quantite) {
        int n = poids.length;
        int[] parts = new int[n];
        long somme = 0;
        for (int p : poids) somme += Math.max(0, p);
        if (somme == 0 || quantite <= 0) return parts;
        int aPartager = (int) Math.min(quantite, somme);
        double[] restes = new double[n];
        int distribue = 0;
        for (int i = 0; i < n; i++) {
            double exact = Math.max(0, poids[i]) * (double) aPartager / somme;
            parts[i] = (int) Math.floor(exact);
            restes[i] = exact - parts[i];
            distribue += parts[i];
        }
        while (distribue < aPartager) {
            int meilleur = -1;
            for (int i = 0; i < n; i++) {
                if (parts[i] < Math.max(0, poids[i]) && (meilleur < 0 || restes[i] > restes[meilleur])) meilleur = i;
            }
            if (meilleur < 0) break;
            parts[meilleur]++;
            restes[meilleur] = -1;
            distribue++;
        }
        return parts;
    }
}
