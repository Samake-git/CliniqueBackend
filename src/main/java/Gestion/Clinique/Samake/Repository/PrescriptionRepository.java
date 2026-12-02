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
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Prescription> findForUpdateById(Integer id);

    /** Prescriptions de la structure, une page à la fois, filtrées par patient, commentaire ou numéro. */
    @Query("""
        select pr from Prescription pr left join pr.patient p where :motif = '%%'
          or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''), ' ', coalesce(pr.commentaire, ''), ' ',
                          cast(pr.id as string))) like :motif escape '\\'
        """)
    Page<Prescription> rechercher(String motif, Pageable page);
}
