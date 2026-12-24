package Gestion.Clinique.Samake.Repository;


import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.Query;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Prescription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

public interface PrescriptionRepository extends JpaRepository<Prescription, Integer> {
    List<Prescription> findByPatient(Patient patient);
    @Query("select p from Prescription p left join fetch p.patient where p.id in :ids order by p.id")
    List<Prescription> avecPatient(java.util.Collection<Integer> ids);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Prescription> findForUpdateById(Integer id);

    /** Prescriptions de la structure, une page à la fois, filtrées par patient, commentaire ou numéro. */
    @Query("""
        select pr from Prescription pr left join pr.patient p left join pr.medecin m where (:motif = '%%'
          or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''), ' ', coalesce(pr.commentaire, ''), ' ',
                          cast(pr.numero as string))) like :motif escape '\\')
          and (m.id = :lecteurId
            or :soignant = true and not exists (select a.id from AccesDossier a where a.patientId = p.id)
            or exists (select a.id from AccesDossier a where a.patientId = p.id and a.utilisateurId = :lecteurId))
        """)
    Page<Prescription> rechercher(String motif, Long lecteurId, boolean soignant, Pageable page);

    /** Ordonnances récentes qui ont des médicaments et dont rien n’a encore été délivré : la file de la pharmacie. */
    @Query("""
        select pr from Prescription pr where pr.datePrescription >= :depuis
          and exists (select d from PrescriptionDetail d where d.prescription = pr)
          and not exists (select v from Delivrance v where v.detail.prescription = pr)
        order by pr.id desc""")
    List<Prescription> aServir(java.util.Date depuis, Pageable page);
}
