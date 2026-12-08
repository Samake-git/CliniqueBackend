package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.Triage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/** Constantes historisées : la dernière révision de la fiche de triage de chaque passage du patient. */
public interface ConstanteRepository extends JpaRepository<Triage, Long> {
    @Query("""
        select t from Triage t join fetch t.ticket k
        where k.patient.id = :patientId
          and t.revision = (select max(r.revision) from Triage r where r.ticket = t.ticket)
        order by t.dateSaisie desc
        """)
    List<Triage> historique(Long patientId, Pageable page);
}
