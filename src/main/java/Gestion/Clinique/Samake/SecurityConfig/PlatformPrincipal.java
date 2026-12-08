package Gestion.Clinique.Samake.SecurityConfig;

import Gestion.Clinique.Samake.Model.RoleType;
import Gestion.Clinique.Samake.Model.Utilisateur;

public class PlatformPrincipal extends Utilisateur {
    public PlatformPrincipal(String email) {
        setEmail(email);
        setNom("Administration plateforme");
        setRoleType(new RoleType("ADMIN"));
    }
    @Override public String getUsername() { return "plateforme:" + getEmail(); }
    @Override public Long getTenantId() { return 1L; }
}
