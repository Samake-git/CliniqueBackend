package Gestion.Clinique.Samake.Numerotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Sur l'identifiant {@code id} d'une vue : la réponse porte aussi {@code numero}, le numéro propre à la structure. */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT})
public @interface Numerote {
    GenreNumero value();
}
