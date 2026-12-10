package Gestion.Clinique.Samake.Repository;

import org.springframework.data.domain.Page;
import Gestion.Clinique.Samake.Model.Analyse;
import Gestion.Clinique.Samake.Model.Patient;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;


@Repository
public interface AnalyseRepository extends JpaRepository<Analyse, Integer> {
    interface TotalEtape {
        Analyse.Etape getEtape();
        long getTotal();
    }

    @Query("select a.etape as etape, count(a) as total from Analyse a where a.etape is not null group by a.etape")
    List<TotalEtape> compterParEtape();
    long countByEtat(String enAttente);
    Optional<Analyse> findById(Long analyseId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Analyse> findForUpdateById(Integer id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Analyse a where a.id = (select s.analyseId from SuiviCritique s where s.id = :suiviId)")
    Optional<Analyse> verrouillerPourSuivi(long suiviId);
    List<Analyse> findByPatient(Patient patient);
    List<Analyse> findByPatient_IdAndEtapeOrderByIdDesc(Long patientId, Analyse.Etape etape);
    List<Analyse> findByEtapeIsNull();
    long countByPatient(Patient patient);
    boolean existsByConsultation_Id(Integer consultationId);
    Slice<Analyse> findByEtapeIsNotNullOrderByIdDesc(Pageable page);
    Slice<Analyse> findByEtapeOrderByIdDesc(Analyse.Etape etape, Pageable page);
    Slice<Analyse> findByConsultation_IdAndEtapeIsNotNullOrderByIdDesc(Integer consultationId, Pageable page);
    List<Analyse> findByConsultation_Ticket_IdAndEtapeOrderByIdAsc(Long ticketId, Analyse.Etape etape);

    List<Analyse> findByConsultation_Ticket_IdAndEtapeInOrderByIdAsc(Long ticketId, java.util.Collection<Analyse.Etape> etapes);
    List<Analyse> findByConsultation_IdAndEtapeIsNotNullOrderByIdAsc(Integer consultationId);
    List<Analyse> findByIdIn(java.util.Collection<Integer> ids);
    List<Analyse> findByEtapeIn(java.util.Collection<Analyse.Etape> etapes);

    /** Paillasse « à réceptionner » : tubes prélevés, pas encore acceptés au laboratoire. */
    @Query("select a from Analyse a where a.etape = Gestion.Clinique.Samake.Model.Analyse.Etape.PRELEVEE"
            + " and a.codeEchantillon is not null and a.recuLe is null order by a.priorite desc, a.id asc")
    Slice<Analyse> aReceptionner(Pageable pagination);

    /** Paillasse « à saisir » : échantillons reçus (ou prélevés sans tube identifié), résultats attendus. */
    @Query("select a from Analyse a where a.etape = Gestion.Clinique.Samake.Model.Analyse.Etape.PRELEVEE"
            + " and (a.recuLe is not null or a.codeEchantillon is null) order by a.priorite desc, a.id asc")
    Slice<Analyse> aSaisir(Pageable pagination);

    /** Examens d'un même tube, retrouvés par le code-barres scanné. */
    List<Analyse> findByCodeEchantillonIgnoreCaseOrderByIdAsc(String codeEchantillon);
    List<Analyse> findByEtapeAndTermineLeAfter(Analyse.Etape etape, java.time.Instant depuis);

    /** Examens validés sur une période : base de la liste des comptes rendus à imprimer. */
    List<Analyse> findByEtapeAndTermineLeBetweenOrderByTermineLeAsc(Analyse.Etape etape, java.time.Instant debut, java.time.Instant fin);
    Slice<Analyse> findByPrioriteAndEtapeInOrderByIdDesc(Analyse.Priorite priorite, java.util.Collection<Analyse.Etape> etapes, Pageable page);

    /**
     * Analyses saisies directement (hors circuit laboratoire), une page à la fois,
     * filtrées par patient, type d'analyse, appareil ou numéro.
     */
    @Query("""
        select a from Analyse a join a.patient p join a.typeAnalyse t where a.etape is null and (:motif = '%%'
          or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''), ' ', coalesce(t.nom, ''), ' ',
                          coalesce(a.appareilUtilise, ''), ' ', cast(a.id as string))) like :motif escape '\\')
        """)
    Page<Analyse> rechercher(String motif, Pageable page);
}
