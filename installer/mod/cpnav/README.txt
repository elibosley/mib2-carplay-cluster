cpnav 2 - CarPlay track and turn arrows on the cluster (MIB2 High, MU1427)

Install or update
  1. Put this card in the slot you use for M.I.B.
  2. Open the engineering menu as you do for M.I.B., then M.I.B. -> Advanced Settings ->
     Run Custom Script -> "Run /mod/custom.sh from m.i.b. SD".
  3. When it says "Installed", restart the unit: hold the power button about 10 seconds.

The card does not have to stay in the car after the install.

Save logs
  Run the same custom script again. Logs go to mod/cpnav/logs/diag-<time>/.

Track text only, no turn arrows
  Create an empty file named MUSIC_ONLY in this folder, run the script, then restart.

Remove
  Create an empty file named UNINSTALL in this folder, run the script, then restart.

If the screen stays black after the restart
  Restart it again, up to three more times (hold the power button about 10 seconds).
  The unit loads the add-on at most 3 times without it reporting in; the fourth start is
  stock. Then run the script with UNINSTALL.
