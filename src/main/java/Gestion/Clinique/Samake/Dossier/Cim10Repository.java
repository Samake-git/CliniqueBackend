package Gestion.Clinique.Samake.Dossier;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface Cim10Repository extends JpaRepository<Cim10, String> {
    /** Codes dont le code ou le libellé contient le motif ; ceux dont le code commence par le motif d'abord. */
    @Query("""
        select c from Cim10 c where c.recherche like :motif escape '\\'
        order by case when c.recherche like :debut escape '\\' then 0 else 1 end, c.code
        """)
    List<Cim10> rechercher(String motif, String debut, Pageable page);

    @Query("select c.code from Cim10 c")
    List<String> codes();
}
