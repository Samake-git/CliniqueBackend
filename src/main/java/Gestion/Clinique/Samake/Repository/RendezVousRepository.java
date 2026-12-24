package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.RendezVous;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RendezVousRepository extends JpaRepository<RendezVous, Integer> {

    @Query("""
        select r from RendezVous r join fetch r.patient left join fetch r.medecin
        where r.jour between :du and :au and (:medecinId is null or r.medecin.id = :medecinId)
        order by r.jour, r.heureDebut, r.id""")
    List<RendezVous> periode(LocalDate du, LocalDate au, Long medecinId);

    /** Demandes faites par les patients, pas encore confirmées, à venir. */
    @Query("""
        select r from RendezVous r join fetch r.patient left join fetch r.medecin
        where r.statut = 'En attente' and r.jour >= :jour and (:medecinId is null or r.medecin.id = :medecinId)
        order by r.jour, r.heureDebut, r.id""")
    List<RendezVous> aConfirmer(LocalDate jour, Long medecinId);

    @Query("select r from RendezVous r left join fetch r.medecin where r.patient.id = :patientId order by r.jour desc, r.heureDebut desc")
    List<RendezVous> duPatient(Long patientId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RendezVous r where r.id = :id")
    Optional<RendezVous> findForUpdateById(int id);

    Optional<RendezVous> findByIdAndPatient_Id(int id, Long patientId);

    /** Rendez-vous du médecin qui se chevauchent avec [debut, fin[ ; les annulés libèrent leur heure. */
    @Query("""
        select r from RendezVous r join fetch r.patient where r.medecin.id = :medecinId and r.jour = :jour
          and r.id <> :ignore and r.statut not in :liberent and r.heureDebut < :fin and r.heureFin > :debut order by r.heureDebut""")
    List<RendezVous> conflitsMedecin(Long medecinId, LocalDate jour, LocalTime debut, LocalTime fin, int ignore, Collection<String> liberent);

    @Query("""
        select r from RendezVous r left join fetch r.medecin where r.patient.id = :patientId and r.jour = :jour
          and r.id <> :ignore and r.statut in ('En attente', 'Confirmé') and r.heureDebut < :fin and r.heureFin > :debut order by r.heureDebut""")
    List<RendezVous> conflitsPatient(Long patientId, LocalDate jour, LocalTime debut, LocalTime fin, int ignore);

    @Query("select r.medecin.id, count(r) from RendezVous r where r.jour = :jour and r.statut not in :liberent and r.medecin is not null group by r.medecin.id")
    List<Object[]> compterParMedecin(LocalDate jour, Collection<String> liberent);

    long countByPatient_IdAndStatutAndJourGreaterThanEqual(Long patientId, String statut, LocalDate jour);

    List<RendezVous> findByEmploiDuTemps_Id(Long plageId);

    @Query("""
        select r from RendezVous r join fetch r.patient left join fetch r.medecin
        where r.statut = 'Confirmé' and r.jour = :jour and r.rappeleLe is null and (r.creeLe is null or r.creeLe < :avant)""")
    List<RendezVous> aRappeler(LocalDate jour, Instant avant);
}
