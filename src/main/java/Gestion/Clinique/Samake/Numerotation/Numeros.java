package Gestion.Clinique.Samake.Numerotation;

import Gestion.Clinique.Samake.Depense.Depense;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import jakarta.persistence.EntityManager;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Passe de l'identifiant technique au numéro de la structure, et l'inverse. Une autre structure n'obtient rien. */
@Component
public class Numeros {
    private record Cle(long structure, String sorte, long id) {}
    private record Compte(String nom, long jusqua) {}
    private static final String FACTURE_DE_VISITE = "FACTURE_DE_VISITE";
    /** Un compte renommé garde son ancien nom à l'écran cinq minutes au plus. */
    private static final long DUREE_NOM = java.time.Duration.ofMinutes(5).toMillis();

    private final EntityManager em;
    /** Un numéro ne change jamais : gardé en mémoire (les plus utilisés). */
    private final Map<Cle, Long> connus = recents(50_000);
    private final Map<Cle, Compte> comptes = recents(5_000);

    public Numeros(EntityManager em) { this.em = em; }

    private static <V> Map<Cle, V> recents(int maximum) {
        return Collections.synchronizedMap(new LinkedHashMap<>(256, .75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Cle, V> plusAncien) { return size() > maximum; }
        });
    }

    /** Numéro vu en chargeant le document lui-même (voir {@link NumeroCharge}). */
    void retenir(long structure, GenreNumero genre, long id, long numero) { connus.put(new Cle(structure, genre.name(), id), numero); }

    public Long numero(GenreNumero genre, Number id) {
        if (id == null || id.longValue() <= 0) return null;
        Cle cle = new Cle(StructureContext.id(), genre.name(), id.longValue());
        Long connu = connus.get(cle);
        if (connu != null) return connu;
        Long lu = premier(em.createQuery("select e.numero from " + genre.entite + " e where e.id = :id", Long.class)
                .setParameter("id", identifiant(genre, id.longValue())).getResultList());
        if (lu != null) connus.put(cle, lu);
        return lu;
    }

    /** Identifiant du document qui porte ce numéro dans la structure courante ; null s'il n'existe pas. */
    public Long id(GenreNumero genre, long numero) {
        List<Number> ids = em.createQuery("select e.id from " + genre.entite + " e where e.numero = :numero", Number.class)
                .setParameter("numero", numero).setMaxResults(1).getResultList();
        return ids.isEmpty() ? null : ids.get(0).longValue();
    }

    /** Dépense nº {@code numero} de l'année donnée ; sans année, la plus récente qui porte ce numéro. */
    public Long depense(long numero, Integer annee) {
        return em.createQuery("select d from Depense d where d.numero = :numero order by d.id desc", Depense.class)
                .setParameter("numero", numero).getResultList().stream()
                .filter(d -> annee == null || d.anneeNumero() == annee).map(Depense::getId).findFirst().orElse(null);
    }

    /** Numéro à montrer pour un document cité par son type ({@code source}) : facture de la visite, ordonnance, séjour… */
    public Long source(String source, Number id) {
        if (id == null || source == null) return null;
        return switch (source) {
            case "FACTURE" -> {
                Cle cle = new Cle(StructureContext.id(), FACTURE_DE_VISITE, id.longValue());
                Long facture = connus.get(cle);
                if (facture == null) {
                    facture = premier(em.createQuery("select f.numero from Facture f where f.ticket.id = :id", Long.class)
                            .setParameter("id", id.longValue()).getResultList());
                    if (facture != null) connus.put(cle, facture);
                }
                yield facture != null ? facture : numero(GenreNumero.TICKET, id);
            }
            case "VISITE" -> numero(GenreNumero.TICKET, id);
            case "ORDONNANCE", "PHARMACIE" -> numero(GenreNumero.ORDONNANCE, id);
            case "SEJOUR" -> numero(GenreNumero.SEJOUR, id);
            case "REEDUCATION" -> numero(GenreNumero.REEDUCATION, id);
            default -> null;
        };
    }

    public String dossier(Number patient) {
        return patient == null ? null : premier(em.createQuery("select p.numeroDossier from Patient p where p.id = :id", String.class)
                .setParameter("id", patient.longValue()).getResultList());
    }

    /** Nom de la personne derrière un compte ; jamais donné au portail patient. */
    public String compte(Number id) {
        if (id == null) return null;
        var connecte = SecurityContextHolder.getContext().getAuthentication();
        if (connecte == null || connecte.getPrincipal() instanceof Patient) return null;
        Cle cle = new Cle(StructureContext.id(), "COMPTE", id.longValue());
        Compte connu = comptes.get(cle);
        if (connu != null && connu.jusqua() > System.currentTimeMillis()) return connu.nom();
        String nom = premier(em.createQuery("select trim(concat(coalesce(u.prenom, ''), ' ', coalesce(u.nom, ''))) from Utilisateur u where u.id = :id", String.class)
                .setParameter("id", id.longValue()).getResultList());
        comptes.put(cle, new Compte(nom, System.currentTimeMillis() + DUREE_NOM));
        return nom;
    }

    private static Object identifiant(GenreNumero genre, long id) {
        return switch (genre) {
            case CONSULTATION, ORDONNANCE, ANALYSE -> Math.toIntExact(id);
            default -> id;
        };
    }

    private static <T> T premier(List<T> liste) { return liste.isEmpty() ? null : liste.get(0); }
}
