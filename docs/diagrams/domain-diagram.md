## Domæne-diagram

```mermaid
classDiagram
    class Bruger {
        +id
        +navn
        +email
        +rolle
        +kompetencer
    }

    class Projekt {
        +id
        +titel
        +beskrivelse
        +startDato
        +deadline
        +timer
    }

    class Delprojekt {
        +id
        +titel
        +status
        +startDato
        +deadline
    }

    class Opgave {
        +id
        +titel
        +beskrivelse
        +timer
        +deadline
        +status
        +kraeverKompetence
    }

    Bruger "1" --> "0..*" Projekt : opretter og styrer 
    Projekt "1" --> "0..*" Delprojekt : indeholder
    Delprojekt "1" --> "0..*" Opgave : indeholder
    Opgave "0..1" --> "0..*" Opgave : har delopgaver
    Bruger "0..*" --> "0..*" Opgave :  medarbejder
```
