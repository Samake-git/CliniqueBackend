package Gestion.Clinique.Samake.Repository;


import Gestion.Clinique.Samake.Model.PrescriptionDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface PrescriptionDetailRepository extends JpaRepository<PrescriptionDetail, Integer> {

    List<PrescriptionDetail> findByPrescriptionId(Integer prescriptionId);

    /** Médicaments déjà prescrits dans la structure, les plus fréquents d’abord : nom, forme, voie. */
    @Query("""
        select d.nomMedicament, max(d.forme), max(d.voie), count(d) from PrescriptionDetail d
        where d.nomMedicament is not null group by d.nomMedicament order by count(d) desc""")
    List<Object[]> medicamentsPrescrits(org.springframework.data.domain.Pageable page);

}

