package Gestion.Clinique.Samake.Numerotation;

import org.hibernate.annotations.ValueGenerationType;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Numéro propre à la structure, donné à l'enregistrement : 1, 2, 3… sans trou même si l'enregistrement échoue.
 * L'identifiant technique ({@code id}) reste commun à toute la base ; il ne doit jamais être montré comme un numéro.
 */
@ValueGenerationType(generatedBy = GenerateurNumero.class)
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface NumeroStructure {
    GenreNumero value();
}
