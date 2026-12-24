package Gestion.Clinique.Samake.Caisse;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RecuCaisseRepository extends JpaRepository<RecuCaisse, Long> {
    Optional<RecuCaisse> findByReferenceSaisie(String referenceSaisie);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RecuCaisse r where r.id = :id")
    Optional<RecuCaisse> verrouiller(@Param("id") Long id);

    @Query("select r from RecuCaisse r join fetch r.patient where r.emisLe >= :debut and r.emisLe < :fin order by r.id desc")
    List<RecuCaisse> duJour(@Param("debut") Instant debut, @Param("fin") Instant fin);

    @Query("select r from RecuCaisse r where r.patient.id = :patient order by r.id desc")
    List<RecuCaisse> duPatient(@Param("patient") Long patient);

    /** Reçus valables qui ont déjà réglé une partie de cette dette, du plus ancien au plus récent. */
    @Query("select distinct r from RecuCaisse r join r.lignes l where l.source = :source and l.sourceId = :id and r.annuleLe is null order by r.id")
    List<RecuCaisse> reglant(@Param("source") SourceDu source, @Param("id") Long id);

    /** Les mêmes, pour plusieurs dettes d'un même service à la fois. */
    @Query("select distinct r from RecuCaisse r join r.lignes l where l.source = :source and l.sourceId in :ids and r.annuleLe is null order by r.id")
    List<RecuCaisse> reglantUne(@Param("source") SourceDu source, @Param("ids") java.util.Collection<Long> ids);

    /** Patients qui ont déjà payé à la caisse, le dernier venu d'abord ; {@code terme} en minuscules, entouré de %. */
    @Query("select p from Patient p where exists (select 1 from RecuCaisse r where r.patient = p) and (lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''))) like :terme"
            + " or lower(concat(coalesce(p.nom, ''), ' ', coalesce(p.prenom, ''))) like :terme or lower(coalesce(p.numeroDossier, '')) like :terme"
            + " or coalesce(p.phone, '') like :terme) order by (select max(r.id) from RecuCaisse r where r.patient = p) desc")
    List<Gestion.Clinique.Samake.Model.Patient> payeurs(@Param("terme") String terme, org.springframework.data.domain.Pageable page);
}
