package Gestion.Clinique.Samake.config;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import java.lang.annotation.*;

/**
 * Déclare explicitement le ou les modules payants qu'une route API consomme.
 * Tous les modules listés doivent être actifs dans l'abonnement de la structure
 * (par exemple l'encaissement d'une analyse exige LABORATOIRE et ACCUEIL).
 *
 * Posée sur une classe, elle s'applique à toutes ses routes ; posée sur une méthode,
 * elle remplace la déclaration de la classe. Une route sans {@link ModuleRequis}
 * ni {@link Acces} est refusée (403) : voir {@link ModuleInterceptor}.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface ModuleRequis {
    ModuleStructure[] value();
}
