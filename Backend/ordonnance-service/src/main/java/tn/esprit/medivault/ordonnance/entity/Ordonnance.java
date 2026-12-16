package tn.esprit.medivault.ordonnance.entity;



import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "ordonnance")
public class Ordonnance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String code;

    @Column(nullable = false)
    private String patientId;

    @Column(nullable = false)
    private String medecinId;

    private Long consultationId;

    @Column(nullable = false)
    private LocalDate dateEmission;

    @Column(nullable = false)
    private LocalDate dateExpiration;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40, columnDefinition = "varchar(40)")
    private StatutOrdonnance statut;

    @Column(nullable = false)
    private boolean statutModifieParPharmacien = false;

    @OneToMany(mappedBy = "ordonnance", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<LigneOrdonnance> lignes = new ArrayList<>();

    // Constructeurs
    public Ordonnance() {}

    // Getters et Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getMedecinId() { return medecinId; }
    public void setMedecinId(String medecinId) { this.medecinId = medecinId; }
    public Long getConsultationId() { return consultationId; }
    public void setConsultationId(Long consultationId) { this.consultationId = consultationId; }
    public LocalDate getDateEmission() { return dateEmission; }
    public void setDateEmission(LocalDate dateEmission) { this.dateEmission = dateEmission; }
    public LocalDate getDateExpiration() { return dateExpiration; }
    public void setDateExpiration(LocalDate dateExpiration) { this.dateExpiration = dateExpiration; }
    public StatutOrdonnance getStatut() { return statut; }
    public void setStatut(StatutOrdonnance statut) { this.statut = statut; }
    public boolean isStatutModifieParPharmacien() { return statutModifieParPharmacien; }
    public void setStatutModifieParPharmacien(boolean statutModifieParPharmacien) {
        this.statutModifieParPharmacien = statutModifieParPharmacien;
    }
    public List<LigneOrdonnance> getLignes() { return lignes; }
    public void setLignes(List<LigneOrdonnance> lignes) { this.lignes = lignes; }
}