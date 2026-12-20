cpnav 2 - CarPlay track, turn arrows, distance and travel time on the cluster (MIB2 High, MU1427)

Before the first install: SSH
  The cluster part changes how the screen starts, so it is only installed once SSH is on the
  unit: that is the way back if the screen stays black. Put the card in, then in M.I.B. ->
  Advanced Settings -> Install SSHD -> "install SSHD server on unit". Then check that you can
  log in (see RECOVERY.txt). Without SSH the script installs only the iPhone part.

Install or update
  1. Put this card in the slot you use for M.I.B.
  2. Open the engineering menu as you do for M.I.B., then M.I.B. -> Advanced Settings ->
     Run Custom Script -> "Run /mod/custom.sh from m.i.b. SD".
  3. When it says "Installed", restart the unit: hold the power button about 10 seconds.
  If it says STOP, nothing was changed; the message says why. A damaged copy on the card is
  found before anything is installed: copy the package to the card again.

The card does not have to stay in the car after the install.

Save logs
  Run the same custom script again. Logs go to mod/cpnav/logs/diag-<time>/.

Track text only, no turn arrows
  Create an empty file named MUSIC_ONLY in this folder, run the script, then restart.

Remove
  Create an empty file named UNINSTALL in this folder, run the script, then restart.

If the screen stays black after the restart
  Restart it again, up to three more times (hold the power button about 10 seconds).
  The add-on reports in once the unit has run with it for about 30 seconds. The unit loads
  it at most 3 times without that report; the fourth start is stock. Then run the script
  with UNINSTALL. If that does not help, see RECOVERY.txt.

If the track text and arrows stop appearing
  Three starts in a row that each ended within 30 seconds also count as failed starts, and
  the unit then starts stock. Run the script again to switch the add-on back on.
