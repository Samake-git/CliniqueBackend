package Gestion.Clinique.Samake.Maternite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface NouveauNeRepository extends JpaRepository<NouveauNe, Long> {
    List<NouveauNe> findByAccouchement_IdOrderByRangAsc(Long accouchement);

    List<NouveauNe> findByAccouchement_IdIn(Collection<Long> accouchements);

    @org.springframework.data.jpa.repository.Query("""
            select n from NouveauNe n join fetch n.accouchement a join fetch a.grossesse g
            where g.patient.id = :mere order by a.survenuLe desc, n.rang asc""")
    List<NouveauNe> deLaMere(@org.springframework.data.repository.query.Param("mere") Long mere);

    java.util.Optional<NouveauNe> findFirstByPatient_Id(Long patient);
}
