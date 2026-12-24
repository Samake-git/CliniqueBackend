package Gestion.Clinique.Samake.Maternite;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface GrossesseRepository extends JpaRepository<Grossesse, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from Grossesse g where g.id = :id")
    Optional<Grossesse> verrouiller(@Param("id") Long id);

    boolean existsByPatient_IdAndStatut(Long patient, Grossesse.Statut statut);

    /** Grossesses en cours, filtrées et paginées côté base (index statut + terme) : tient la charge avec des centaines de milliers de dossiers. */
    @Query(value = """
            select g from Grossesse g join fetch g.patient p
            where g.statut = Gestion.Clinique.Samake.Maternite.Grossesse$Statut.EN_COURS
              and (:tousTermes = true or g.termePrevu <= :termeAvant)
              and (:q = '' or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''))) like :q
                   or lower(concat(coalesce(p.nom, ''), ' ', coalesce(p.prenom, ''))) like :q
                   or lower(coalesce(p.numeroDossier, '')) like :q or coalesce(p.phone, '') like :q)
            order by g.termePrevu asc, g.id asc""",
            countQuery = """
            select count(g) from Grossesse g join g.patient p
            where g.statut = Gestion.Clinique.Samake.Maternite.Grossesse$Statut.EN_COURS
              and (:tousTermes = true or g.termePrevu <= :termeAvant)
              and (:q = '' or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''))) like :q
                   or lower(concat(coalesce(p.nom, ''), ' ', coalesce(p.prenom, ''))) like :q
                   or lower(coalesce(p.numeroDossier, '')) like :q or coalesce(p.phone, '') like :q)""")
    org.springframework.data.domain.Page<Grossesse> pageEnCours(@Param("tousTermes") boolean tousTermes, @Param("termeAvant") LocalDate termeAvant,
                                                               @Param("q") String q, Pageable page);

    /**
     * PostgreSQL refuse un paramètre nul dont il ne peut deviner le type (« :x is null ») : les filtres absents
     * sont donc passés comme valeurs neutres (tous les termes, recherche vide).
     */
    default org.springframework.data.domain.Page<Grossesse> pageEnCours(LocalDate termeAvant, String q, Pageable page) {
        return pageEnCours(termeAvant == null, termeAvant == null ? LocalDate.of(9999, 12, 31) : termeAvant, q == null ? "" : q, page);
    }

    @Query(value = """
            select g from Grossesse g join fetch g.patient p
            where g.statut <> Gestion.Clinique.Samake.Maternite.Grossesse$Statut.EN_COURS and g.finLe >= :depuis
              and (:q = '' or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''))) like :q
                   or lower(concat(coalesce(p.nom, ''), ' ', coalesce(p.prenom, ''))) like :q
                   or lower(coalesce(p.numeroDossier, '')) like :q or coalesce(p.phone, '') like :q)
            order by g.finLe desc, g.id desc""",
            countQuery = """
            select count(g) from Grossesse g join g.patient p
            where g.statut <> Gestion.Clinique.Samake.Maternite.Grossesse$Statut.EN_COURS and g.finLe >= :depuis
              and (:q = '' or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''))) like :q
                   or lower(concat(coalesce(p.nom, ''), ' ', coalesce(p.prenom, ''))) like :q
                   or lower(coalesce(p.numeroDossier, '')) like :q or coalesce(p.phone, '') like :q)""")
    org.springframework.data.domain.Page<Grossesse> pageTermineesFiltre(@Param("depuis") LocalDate depuis, @Param("q") String q, Pageable page);

    default org.springframework.data.domain.Page<Grossesse> pageTerminees(LocalDate depuis, String q, Pageable page) {
        return pageTermineesFiltre(depuis, q == null ? "" : q, page);
    }

    /**
     * Grossesses en cours, lot après lot : chaque lot reprend après la dernière grossesse lue (terme puis identifiant).
     * Contrairement aux pages, la base ne recompte pas le total et ne relit pas les lots précédents.
     */
    @Query("""
            select g from Grossesse g join fetch g.patient p
            where g.statut = Gestion.Clinique.Samake.Maternite.Grossesse$Statut.EN_COURS
              and g.termePrevu >= :terme and (g.termePrevu > :terme or g.id > :id)
              and (:q = '' or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''))) like :q
                   or lower(concat(coalesce(p.nom, ''), ' ', coalesce(p.prenom, ''))) like :q
                   or lower(coalesce(p.numeroDossier, '')) like :q or coalesce(p.phone, '') like :q)
            order by g.termePrevu asc, g.id asc""")
    List<Grossesse> enCoursApres(@Param("terme") LocalDate terme, @Param("id") Long id, @Param("q") String q, Pageable lot);

    long countByStatut(Grossesse.Statut statut);

    @Query("select count(g) from Grossesse g where g.statut = Gestion.Clinique.Samake.Maternite.Grossesse$Statut.EN_COURS and g.termePrevu <= :avant")
    long termeAvant(@Param("avant") LocalDate avant);

    @Query("select g from Grossesse g where g.patient.id = :patient order by g.ouverteLe desc, g.id desc")
    List<Grossesse> dePatiente(@Param("patient") Long patient);
}
