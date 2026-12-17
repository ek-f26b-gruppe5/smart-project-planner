## Beslutningsflow-diagram

```mermaid
flowchart TD
    Start([Start: Bruger logger ind]) --> CheckRolle{Hvilken rolle har brugeren?}

    subgraph ManagerFlow ["Manager (Projektleder)"]
        OpretProjekt[Opret projekt] --> OpretDelprojekt[Opret delprojekt]
        OpretDelprojekt --> OpretOpgave[Opret opgave under delprojekt]
        OpretOpgave --> KraeverKompetence{Kræver opgaven en kompetence?}
        KraeverKompetence -->|Ja| VaelgKompetence[Vælg påkrævet kompetence]
        KraeverKompetence -->|Nej| TildelMedarbejdere[Tildel medarbejdere til opgave]
        VaelgKompetence --> TildelMedarbejdere
        TildelMedarbejdere --> FlereOpgaver{Flere opgaver eller delprojekter?}
        FlereOpgaver -->|Flere opgaver| OpretOpgave
        FlereOpgaver -->|Nyt delprojekt| OpretDelprojekt
    end

    subgraph EmployeeFlow ["Employee (Medarbejder)"]
        SeOpgaver[Se egne tildelte opgaver] --> OpdaterStatus[Udfør arbejde & opdater opgavestatus]
    end

    CheckRolle -->|MANAGER| OpretProjekt
    CheckRolle -->|EMPLOYEE| SeOpgaver
    FlereOpgaver -->|Nej: Klar til udførelse| SeOpgaver

    OpdaterStatus --> AlleFaerdige{Er alle opgaver færdige?}
    AlleFaerdige -->|Nej| OpdaterStatus
    AlleFaerdige -->|Ja| AfslutProjekt[Manager afslutter projekt]
    AfslutProjekt --> Slut([Slut])
```
