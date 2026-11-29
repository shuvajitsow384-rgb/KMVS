1. Package com.aistudio.kalimata.rebuild. Firebase project amar-dukan-40808, default Firestore database. minSdk 24. Kotlin, Jetpack Compose, Room, Firebase Auth and Firestore.
2. Firebase settings come from app/google-services.json, which I add myself. Never invent keys or project IDs.
3. The data already exists in Firestore. Use the collection names, document IDs and field names in docs/SPEC.md exactly. Never rename, remove or retype a field.
4. Offline first. The UI reads Room. Firestore snapshot listeners merge into Room. A local row with needsSync = true wins until it is pushed.
5. Build only the phase I ask for. Do not touch files outside it.
6. Never auto-seed sample data. Never delete or overwrite Firestore data from startup code.
7. Show sync and Firestore errors in the UI with a sync status badge. Do not only log them.
8. All screens support English and Bengali with a language toggle.
9. Do not add REQUEST_INSTALL_PACKAGES. Do not download or run remote code.
