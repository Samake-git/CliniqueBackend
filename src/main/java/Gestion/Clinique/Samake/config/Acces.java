package Gestion.Clinique.Samake.config;

import java.lang.annotation.*;

/**
 * Déclare une route API qui ne dépend d'aucun module payant précis.
 * Posée sur une classe, elle s'applique à toutes ses routes ; posée sur une méthode,
 * elle remplace la déclaration de la classe.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface Acces {
    Perimetre value();

    enum Perimetre {
        /** Route ouverte ou d'authentification : aucun contrôle d'abonnement. */
        PUBLIC,
        /** Console de l'opérateur de la plateforme : aucun contrôle d'abonnement. */
        PLATEFORME,
        /**
         * Compte d'une structure, même si son abonnement est expiré ou vide
         * (paramètres, fichiers, gestion de l'abonnement et paiement).
         */
        STRUCTURE,
        /** Socle commun : la structure doit avoir un abonnement en cours avec au moins un module. */
        ABONNEMENT_ACTIF
    }
}
