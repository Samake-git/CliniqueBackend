package Gestion.Clinique.Samake.Hospitalisation;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SejourRepository extends JpaRepository<Sejour, Long> {
    /** Verrou sur le patient : deux admissions simultanées du même patient sont sérialisées. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Patient p where p.id = :id")
    Optional<Gestion.Clinique.Samake.Model.Patient> verrouillerPatient(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Sejour s where s.id = :id")
    Optional<Sejour> verrouiller(@Param("id") Long id);

    boolean existsByPatient_IdAndSortieLeIsNull(Long patientId);

    /** Tous les séjours d'un patient, le plus récent d'abord (dossier patient). */
    @Query("""
            select s from Sejour s join fetch s.lit l join fetch l.chambre c join fetch c.unite
            where s.patient.id = :patient order by s.entreeLe desc, s.id desc""")
    List<Sejour> duPatient(@Param("patient") Long patient);

    /** Sommes seulement (sans charger les dossiers) : de quoi trouver les séjours qui ne sont pas soldés. */
    @Query("select p.sejour.id, p.debut, p.fin, p.sejour.sortieLe, p.tarifNuitee from Placement p where p.sejour.sortieLe is not null order by p.id")
    List<Object[]> placementsDesSejoursFinis();

    @Query("select a.sejour.id, sum(a.quantite * a.prixUnitaire) from ActeSejour a where a.annuleLe is null and a.sejour.sortieLe is not null group by a.sejour.id")
    List<Object[]> actesDesSejoursFinis();

    @Query("select r.sejour.id, sum(r.montant) from ReglementSejour r where r.annuleLe is null and r.sejour.sortieLe is not null group by r.sejour.id")
    List<Object[]> encaisseDesSejoursFinis();

    /** Sans la fiche du patient : la joindre obligerait la base à parcourir tous les patients de la structure. */
    @Query("""
            select s from Sejour s join fetch s.lit l join fetch l.chambre c join fetch c.unite
            where s.id in :ids or s.sortieLe is null order by s.id""")
    List<Sejour> enCoursEt(@Param("ids") Collection<Long> ids);

    @Query("select s from Sejour s join fetch s.patient join fetch s.lit l join fetch l.chambre c join fetch c.unite where s.id in :ids")
    List<Sejour> avecPatient(@Param("ids") Collection<Long> ids);

    /** Séjour en cours du patient (un seul en pratique). */
    @Query("""
            select s from Sejour s join fetch s.lit l join fetch l.chambre c join fetch c.unite
            where s.patient.id = :patient and s.sortieLe is null order by s.entreeLe desc""")
    List<Sejour> enCoursDuPatient(@Param("patient") Long patient);

    @Query("select s from Sejour s join fetch s.patient join fetch s.lit where s.sortieLe is null and s.lit.id in :lits")
    List<Sejour> enCoursSurLits(@Param("lits") Collection<Long> lits);

    @Query("""
            select s from Sejour s join fetch s.patient p join fetch s.lit l join fetch l.chambre c join fetch c.unite
            where s.sortieLe is null and (:terme = '' or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''))) like :motif
              or lower(coalesce(p.numeroDossier, '')) like :motif)
            order by s.entreeLe desc, s.id desc""")
    Slice<Sejour> enCours(@Param("terme") String terme, @Param("motif") String motif, Pageable page);

    @Query("""
            select s from Sejour s join fetch s.patient p join fetch s.lit l join fetch l.chambre c join fetch c.unite
            where s.sortieLe is not null and (:terme = '' or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''))) like :motif
              or lower(coalesce(p.numeroDossier, '')) like :motif)
            order by s.sortieLe desc, s.id desc""")
    Slice<Sejour> termines(@Param("terme") String terme, @Param("motif") String motif, Pageable page);
}
