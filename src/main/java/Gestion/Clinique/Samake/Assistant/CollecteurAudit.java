package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Depense.Depense;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Service.StructureAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Rassemble les faits de l'audit par des requêtes d'agrégation (comptages seulement, aucune donnée de patient chargée).
 * Toutes les entités interrogées portent l'identifiant de structure : Hibernate filtre sur la structure courante,
 * l'audit ne peut donc pas lire une autre structure. Délai maximal de la transaction : 5 secondes.
 */
@Component
@RequiredArgsConstructor
public class CollecteurAudit {
    @PersistenceContext
    private EntityManager em;
    private final StructureAccess structures;

    @Transactional(readOnly = true, timeout = 5)
    public DonneesAudit collecter() {
        Structure s = structures.current();
        Map<String, Long> parRole = new HashMap<>();
        for (Object[] ligne : em.createQuery("select u.roleType.nom, count(u) from Utilisateur u group by u.roleType.nom", Object[].class)
                .getResultList()) {
            if (ligne[0] != null) parRole.put((String) ligne[0], (Long) ligne[1]);
        }
        long personnel = parRole.entrySet().stream().filter(e -> !"PATIENT".equals(e.getKey())).mapToLong(Map.Entry::getValue).sum();
        long medecins = parRole.getOrDefault("MEDECIN", 0L);
        long medecinsSansOrdre = nombre("select count(u) from Utilisateur u where u.roleType.nom = 'MEDECIN' "
            + "and (u.numeroOrdre is null or trim(u.numeroOrdre) = '')");
        long tarifs = nombre("select count(m) from MotifConsultation m");
        long gratuits = nombre("select count(m) from MotifConsultation m where m.prix <= 0");
        long patients = nombre("select count(p) from Patient p");
        long sansDossier = nombre("select count(p) from Patient p where p.numeroDossier is null or trim(p.numeroDossier) = ''");
        List<Long> seuils = em.createQuery("select p.seuilValidation from ParametreDepense p order by p.id", Long.class)
            .setMaxResults(1).getResultList();
        long budgets = nombre("select count(c) from CategorieDepense c where c.actif = true and c.budgetMensuel > 0");
        Instant depuis = Instant.now().minus(90, ChronoUnit.DAYS);
        long payees = em.createQuery("select count(d) from Depense d where d.statut = :s and d.payeLe >= :depuis", Long.class)
            .setParameter("s", Depense.Statut.PAYEE).setParameter("depuis", depuis).getSingleResult();
        long sansPiece = em.createQuery("select count(d) from Depense d where d.statut = :s and d.payeLe >= :depuis "
                + "and d.justificatifNom is null", Long.class)
            .setParameter("s", Depense.Statut.PAYEE).setParameter("depuis", depuis).getSingleResult();
        long enAttente = em.createQuery("select count(d) from Depense d where d.statut = :s and d.creeLe < :limite", Long.class)
            .setParameter("s", Depense.Statut.A_VALIDER).setParameter("limite", Instant.now().minus(7, ChronoUnit.DAYS)).getSingleResult();

        var modules = s.getModules().isEmpty() ? EnumSet.noneOf(Gestion.Clinique.Samake.Model.ModuleStructure.class) : EnumSet.copyOf(s.getModules());
        return new DonneesAudit(s.getTypeStructure(), present(s.getNom()), present(s.getAdresse()), present(s.getTelephone()),
            present(s.getAgrement()), present(s.getLogo()), present(s.getCachet()), modules, s.moduleActif(null), s.getAbonnementJusquau(),
            personnel, Map.copyOf(parRole), medecins, medecinsSansOrdre, tarifs, gratuits, patients, sansDossier,
            seuils.isEmpty() ? null : seuils.get(0), budgets, payees, sansPiece, enAttente);
    }

    private long nombre(String jpql) {
        return em.createQuery(jpql, Long.class).getSingleResult();
    }

    private static boolean present(String valeur) {
        return valeur != null && !valeur.isBlank();
    }
}
