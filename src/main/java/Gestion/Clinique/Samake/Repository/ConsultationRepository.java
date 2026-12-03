package Gestion.Clinique.Samake.Repository;



import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.Query;
import Gestion.Clinique.Samake.Model.Consultation;
import Gestion.Clinique.Samake.Model.Patient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ConsultationRepository extends JpaRepository<Consultation, Integer> {
    // Méthode pour récupérer les consultations par patient
    List<Consultation> findByPatient(Patient patient);
    boolean existsByTicket_Id(Long ticketId);
    /** Dernières consultations d'un patient, pour la chronologie du dossier. */
    List<Consultation> findTop20ByPatient_IdOrderByDateCreationDesc(Long patientId);
    long countByPatient_Id(Long patientId);

    /** Consultations de la structure, une page à la fois, filtrées par patient, contenu ou numéro. */
    @Query("""
        select c from Consultation c join c.patient p where :motif = '%%'
          or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''), ' ', coalesce(c.description, ''), ' ',
                          coalesce(c.note, ''), ' ', cast(c.id as string))) like :motif escape '\\'
        """)
    Page<Consultation> rechercher(String motif, Pageable page);
}
