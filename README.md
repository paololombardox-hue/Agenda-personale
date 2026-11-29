# Agenda personale

App Android dell'Agenda 2026–2027: impegni, turni di servizio, Biscottometro (stipendio), sincronizzazione con il Calendario Samsung e notifiche su Telegram.

## Scaricare e installare

1. Dal telefono apri la pagina **Releases** di questo repository e scarica **Agenda.apk** dall'ultima versione.
2. Apri il file. Se Android lo chiede, consenti a Chrome (o a «File») di **installare app sconosciute**.
3. Apri l'Agenda, vai in **Altro → Copia di sicurezza → Importa** e scegli il backup salvato prima.

Per aggiornare installa il nuovo APK sopra quello vecchio: i dati restano.

## Come si crea l'APK

A ogni modifica su `main` GitHub Actions compila l'app (workflow «Crea APK») e pubblica l'APK tra le Release. L'app è in `app/src/main/assets/index.html`; il codice Android (`MainActivity.java`) la mostra a schermo intero e aggiunge salvataggio dei file, foto, stampa, sveglia e tasto Indietro.

## Telegram

Dalla versione 23 Telegram manda solo gli impegni: niente meteo al mattino, alle 23:30 o con /meteo. Dopo l'aggiornamento ricopia lo script del calendario (Altro → Calendario Samsung → 📋 Copia script) in script.google.com e pubblica una nuova versione del deployment.
