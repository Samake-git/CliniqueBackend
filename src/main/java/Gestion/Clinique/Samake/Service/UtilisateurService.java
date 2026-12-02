package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import org.springframework.jdbc.core.JdbcTemplate;
import lombok.AllArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@AllArgsConstructor
public class UtilisateurService implements UserDetailsService {


    private UtilisateurRepository utilisateurRepository;
    private JdbcTemplate jdbc;


    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        var structures = jdbc.queryForList("select tenant_id from utilisateur where email = ?", Long.class, username);
        if (structures.size() != 1 || structures.get(0) == null) {
            throw new UsernameNotFoundException("Identifiants incorrects");
        }
        StructureContext.set(structures.get(0));
        return utilisateurRepository.findByEmail(username)
                .orElseThrow(() -> new UsernameNotFoundException("Utilisateur non trouvé : " + username));
    }





}
