package Gestion.Clinique.Samake.Numerotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Comme {@link Numerote}, quand la série dépend du champ {@code source} de la même vue (visite, ordonnance, séjour…). */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT})
public @interface NumeroteSelonSource { }
