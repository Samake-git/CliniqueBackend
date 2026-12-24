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

    /** Visites d'un patient que ce lecteur a le droit de lire, de la plus récente à la plus ancienne. */
    @Query("""
        select c from Consultation c where c.patient.id = :patientId and (c.medecin.id = :lecteurId
            or :soignant = true and not exists (select a.id from AccesDossier a where a.patientId = :patientId)
            or exists (select a.id from AccesDossier a where a.patientId = :patientId and a.utilisateurId = :lecteurId))
        order by c.dateCreation desc, c.id desc
        """)
    Page<Consultation> duPatient(Long patientId, Long lecteurId, boolean soignant, Pageable page);

    /** Consultations de la structure, une page à la fois, filtrées par patient, contenu ou numéro. */
    @Query("""
        select c from Consultation c join c.patient p where (:motif = '%%'
          or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''), ' ', coalesce(c.description, ''), ' ',
                          coalesce(c.note, ''), ' ', cast(c.numero as string))) like :motif escape '\\')
          and (c.medecin.id = :lecteurId
            or :soignant = true and not exists (select a.id from AccesDossier a where a.patientId = p.id)
            or exists (select a.id from AccesDossier a where a.patientId = p.id and a.utilisateurId = :lecteurId))
        """)
    Page<Consultation> rechercher(String motif, Long lecteurId, boolean soignant, Pageable page);

    /** Les mêmes, sans recherche : ni la page ni le total n'ont besoin de lire les patients. */
    @Query("""
        select c from Consultation c where c.medecin.id = :lecteurId
            or :soignant = true and not exists (select a.id from AccesDossier a where a.patientId = c.patient.id)
            or exists (select a.id from AccesDossier a where a.patientId = c.patient.id and a.utilisateurId = :lecteurId)
        """)
    Page<Consultation> dernieres(Long lecteurId, boolean soignant, Pageable page);
}
