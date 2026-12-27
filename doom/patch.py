"""patch.py <doomgeneric source folder>: the few changes the car needs. Run once on a clean copy."""
import sys, os
root = sys.argv[1]
def ed(f, *rs):
    p = os.path.join(root, f); t = open(p, encoding='latin-1').read()
    for a, b in rs:
        if t.count(a) != 1: raise SystemExit('patch.py: %d times instead of once in %s: %s' % (t.count(a), f, a))
        t = t.replace(a, b)
    open(p, 'w', encoding='latin-1').write(t)

# "Quit game" in the menu really ends the program, and an error never looks for a desktop
ed('i_system.c', ('#if ORIGCODE\n    SDL_Quit();\n\n    exit(0);\n#endif', '    exit(0);'),
   ('exit_gui_popup = !M_ParmExists("-nogui");', 'exit_gui_popup = false;'),
   ('return system(ZENITY_BINARY " --help >/dev/null 2>&1") == 0;', 'return 0;'),
   ('result = system(errorboxpath);', 'result = 0;'))
# there's no keyboard: a new saved game gets a name by itself
ed('m_menu.c', ('\tsavegamestrings[choice][0] = 0;', '\tM_snprintf(savegamestrings[choice], SAVESTRINGSIZE, "SAVED GAME %d", choice + 1);'))
# a wall seen from its very edge reads past the end of a table (in the original too)
ed('r_segs.c', ('finetangent[angle]', 'finetangent[angle & (FINEANGLES / 2 - 1)]'))
# two turns between two steps of the game add up; the original keeps only the last, and a click of the knob would get lost
ed('g_game.c', ('mousex = ev->data2*(mouseSensitivity+5)/10;', 'mousex += ev->data2*(mouseSensitivity+5)/10;'))
# the sound effects go to the car (src/sound.c)
ed('i_sound.c', ('static sound_module_t *sound_modules[] = \n{\n', 'extern sound_module_t unit_sound_module;\nstatic sound_module_t *sound_modules[] = \n{\n    &unit_sound_module,\n'))
# src/unit.c wants to know which step of the game it is
ed('d_loop.c', ('static int maketic;', 'int maketic;'))
# leaving the game, for whatever reason, keeps it as the last of the saved games
t = open(os.path.join(root, 'g_game.c'), encoding='latin-1').read()
open(os.path.join(root, 'g_game.c'), 'w', encoding='latin-1').write(t + '''
void G_KeepGame(void)
{
    if (gamestate != GS_LEVEL || !usergame || demoplayback || netgame || players[consoleplayer].playerstate != PST_LIVE)
        return;
    savegameslot = 5;
    M_StringCopy(savedescription, "WHERE I LEFT", sizeof(savedescription));
    G_DoSaveGame();
}
''')
