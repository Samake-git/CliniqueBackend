package Gestion.Clinique.Samake.Numerotation;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.lang.reflect.Field;

/**
 * Un document lu ou enregistré donne son numéro au passage : les listes n'ont plus à le redemander à la base, ligne par ligne,
 * au moment de les envoyer à l'écran.
 */
@Component
public class NumeroCharge {
    private record Champs(GenreNumero genre, Field id, Field numero) {}

    /** Une seule recherche par type de document ; null quand il ne porte pas de numéro. */
    private static final ClassValue<Champs> CHAMPS = new ClassValue<>() {
        @Override
        protected Champs computeValue(Class<?> type) {
            Field id = null, numero = null;
            for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (id == null && f.isAnnotationPresent(Id.class)) id = f;
                    if (numero == null && f.isAnnotationPresent(NumeroStructure.class)) numero = f;
                }
            }
            if (id == null || numero == null) return null;
            id.setAccessible(true);
            numero.setAccessible(true);
            return new Champs(numero.getAnnotation(NumeroStructure.class).value(), id, numero);
        }
    };

    private final ObjectProvider<Numeros> fournisseur;
    /** Demandé une seule fois : cette méthode passe pour chaque document lu. */
    private volatile Numeros numeros;

    public NumeroCharge(ObjectProvider<Numeros> fournisseur) { this.fournisseur = fournisseur; }

    @PostLoad
    @PostPersist
    public void retenir(Object document) {
        Champs champs = CHAMPS.get(document.getClass());
        if (champs == null || !(document instanceof StructureEntity entite) || entite.getTenantId() == null) return;
        try {
            if (champs.id().get(document) instanceof Number id && champs.numero().get(document) instanceof Long numero) {
                numeros().retenir(entite.getTenantId(), champs.genre(), id.longValue(), numero);
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private Numeros numeros() {
        Numeros n = numeros;
        if (n == null) numeros = n = fournisseur.getObject();
        return n;
    }
}
