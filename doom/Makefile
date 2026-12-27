# Doom for the unit's screen, see README.md. A program of its own: nothing here is needed by, or changes, the other parts.
#   make -C doom fetch     once, needs the network: the game's source code and free game data
#   make -C doom -j3       build and check
OUT = $(abspath ..)/build/doom
DL = $(OUT)/dl
RUN = docker run --rm --network none -v $(CURDIR):/d:ro -v $(OUT):/out -v $(OUT)/src:/src:ro -v $(DL):/wad:ro
.PHONY: check fetch unit host demo-1 demo-2 demo-3 script script-ksh script-mksh clean
check: unit host demo-1 demo-2 demo-3 script
	@echo "DOOM CHECKS PASSED"
fetch:
	sh fetch.sh $(DL)
$(DL)/ok:
	@echo "the game is missing: run make -C doom fetch" >&2; exit 1
$(OUT)/src.ok: $(DL)/ok patch.py
	rm -rf $(OUT)/src && mkdir -p $(OUT)/src && cp $(DL)/doomgeneric/doomgeneric/*.[ch] $(OUT)/src/ && python3 -I patch.py $(OUT)/src && touch $@
$(OUT)/doom: $(OUT)/src.ok build.sh sources.txt libc-names.txt src/unit.c src/sound.c src/unit.h src/start.c $(wildcard include/*.h include/sys/*.h)
	$(RUN) mibdev sh /d/build.sh > $(OUT)/build.txt 2>&1 || { tail -30 $(OUT)/build.txt; exit 1; }
	@tail -1 $(OUT)/build.txt
# the unit's own program under qemu, and the same sources here with memory checks
unit: $(OUT)/doom
	@$(RUN) mibdev sh /d/test/unit.sh > $(OUT)/t-unit.txt 2>&1 || { tail -20 $(OUT)/t-unit.txt; exit 1; }; tail -1 $(OUT)/t-unit.txt
$(OUT)/doom-host: $(OUT)/src.ok sources.txt test/host.sh test/fake.c test/fake_nva.c src/unit.c src/sound.c src/unit.h
	@$(RUN) mibwl sh /d/test/host.sh > $(OUT)/t-host.txt 2>&1 || { tail -20 $(OUT)/t-host.txt; exit 1; }
host: $(OUT)/doom-host
	@$(RUN) -e DOOM_SOUND_LIBRARY=/out/fake-nva-host.so mibwl python3 -I /d/test/play.py host /out/doom-host > $(OUT)/t-host.txt 2>&1 || { head -40 $(OUT)/t-host.txt; exit 1; }; tail -1 $(OUT)/t-host.txt
demo-1 demo-2 demo-3: demo-%: $(OUT)/doom-host
	@$(RUN) mibwl python3 -I /d/test/play.py demos /out/doom-host demo$* > $(OUT)/t-demo$*.txt 2>&1 || { head -40 $(OUT)/t-demo$*.txt; exit 1; }; tail -1 $(OUT)/t-demo$*.txt
# the start script, and the wireless guard that starts it
GUARD = $(abspath ..)/build/wireless/wlcp/payload/bt/wlcp-guard.sh
script: script-ksh script-mksh
script-ksh script-mksh: script-%: unit/run.sh test/script.sh
	@[ -f $(GUARD) ] || { echo "run make -C wireless package first" >&2; exit 1; }
	@mkdir -p $(OUT); docker run --rm --network none -v $(CURDIR):/d:ro -v $(GUARD):/guard:ro mibwl sh /d/test/script.sh $* > $(OUT)/t-$@.txt 2>&1 || { cat $(OUT)/t-$@.txt; exit 1; }; tail -1 $(OUT)/t-$@.txt
clean:
	rm -rf $(OUT)
