# If something goes wrong

1. Open FLUID UI → Notifications and turn **System-wide notification styling**
   off, then restart System UI from the Phone tab.
2. If System UI is unstable, disable FLUID UI in LSPosed and restart System UI.
3. If the screen is frozen or System UI keeps crashing, force restart the phone
   (hold **power + volume down** for about 10 seconds). With temporary root, a
   restart removes root, so the module will not load.
4. Uninstall FLUID UI if needed. The module does not write to system partitions.

The automatic restart-loop guard disables styling after three System UI starts
within two minutes. It is a conservative heuristic, not a crash detector, and
may also trip after intentional rapid restarts. Turn the master switch off and
on in FLUID UI to reset the guard.

With permanent root, use your root manager's safe mode to disable modules.
