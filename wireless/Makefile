# Wireless CarPlay for MU1427: a port of chrzanowy/mhi2-wireless-carplay (MU1161 only), see README.md.
# Separate from the dial arrows: nothing here writes outside build/wireless.
#   make -C wireless image     once
#   make -C wireless fetch     once, needs the network: the pinned sources and build tools
#   make -C wireless firmware BACKUP=<M.I.B. backup folder>     once: the unit's btstack
#   make -C wireless -j6       build and check everything; independent checks run at the same time
ROOT = $(abspath ..)
FW = $(ROOT)/firmware
OUT = $(ROOT)/build/wireless
DL = $(OUT)/dl
SRC = $(OUT)/src
LIB = $(OUT)/lib
CARD = $(OUT)/card-src
# the dial arrows' jar, built by make in the folder above
GAUGE = $(ROOT)/build/cluster/cpnav-cluster-full.jar
DOCKER = docker run --rm --network none
BASE = $(DOCKER) -v $(FW):/fw:ro -v $(CURDIR)/test:/test:ro -v $(CURDIR)/port:/port:ro
PROFILE = MU1427
LIBS = libwlcp_bthook.so libwlcp_bthook_probe.so libwlcp_bthook_reg.so libwlcp_bthook_bridge.so
EMU = log probe arm register bridge old changed
STAMP = 202612181200

.PHONY: check upstream verified ota unpack ota-guard packs store-sim store-sim-ksh store-sim-mksh carstate image fetch firmware hook-host hmi ui page buttons doom np crosscheck thunk $(EMU:%=emu-%) route look newlook home cardata shots jar drive card-quick card-full package sim sim-ksh sim-mksh rescue rescue-ksh rescue-mksh update update-ksh update-mksh mac clean
check: hook-host hmi ui page buttons cardata carstate doom np crosscheck thunk $(EMU:%=emu-%) route look newlook home drive card-quick sim rescue update mac ota unpack ota-guard packs store-sim
	@echo "WIRELESS CHECKS PASSED"

image:
	docker build -t mibwl .
fetch:
	sh fetch.sh $(DL)
# upstream commits after the pin that nobody has looked at yet (wireless/upstream.txt); needs the network
upstream:
	sh upstream.sh
BT_SHA = 011908cd4fdee3ace308ec5583efdccac7d2355dca35c2c95cdd35caac736a07
firmware:
	cp "$(BACKUP)/advanced/MU1427-appimg/eso/bin/apps/btstack" $(FW)/btstack
	echo "$(BT_SHA)  $(FW)/btstack" | shasum -a 256 -c -

$(FW)/btstack $(FW)/lsd.jar:
	@echo "$@ is missing: see README.md" >&2; exit 1
$(GAUGE):
	@echo "$@ is missing: run make cluster in $(ROOT)" >&2; exit 1
$(DL)/ok:
	@echo "the sources are missing: run make -C wireless fetch" >&2; exit 1

# the sources with our addresses and names; the identity tables come from the unit's own btstack
$(OUT)/src.ok: $(DL)/ok port/hmi.py port/page.py hmi/Buttons.java hmi/Button.java hmi/UiOnce.java hmi/Doom.java hmi/CarPlayApps.java hmi/CarRecorder.java $(FW)/btstack
	rm -rf $(SRC) && mkdir -p $(SRC) $(LIB) && cp -R $(DL)/wireless/. $(SRC)/ && rm -rf $(SRC)/.git
	python3 -I port/hmi.py $(SRC)
	python3 -I port/page.py $(SRC)
	# upstream's MU1427 profile must describe this unit's own btstack: every header it ships, checked against the binary
	python3 -I $(SRC)/bthook/gen_ids.py --firmware $(PROFILE) --set addrs --check
	for s in base reg text client page; do python3 -I $(SRC)/bthook/gen_ids.py --firmware $(PROFILE) --set $$s --btstack $(FW)/btstack --check || exit 1; done
	touch $@

# upstream's own libraries for this firmware (firmware/MU1427/prebuilt), as shipped: checked, then copied
$(OUT)/lib.ok: $(OUT)/src.ok
	cd $(SRC)/firmware/$(PROFILE)/prebuilt && shasum -a 256 -c --quiet SHA256SUMS
	for l in $(LIBS); do cp $(SRC)/firmware/$(PROFILE)/prebuilt/$$l $(LIB)/$$l || exit 1; done
	touch $@
$(OUT)/btreal: test/btreal.c
	mkdir -p $(OUT)
	$(BASE) -v $(OUT):/out mibdev arm-linux-gnueabi-gcc -marm -O1 -w -pthread -static -Wl,-Ttext-segment=0x20000000 -o /out/btreal /test/btreal.c

# upstream's own tests of the hook (its MU1161 fixtures); this unit's btstack is checked by gen_ids.py above and the emu- levels
hook-host: $(OUT)/src.ok
	$(BASE) -v $(SRC):/src:ro mibwl sh -c 'ln -s $$(ls /usr/bin/clang-* /usr/bin/clang 2>/dev/null | head -1) /usr/local/bin/cc; bash /src/bthook/test/run_test.sh' \
		> $(OUT)/hook-host.txt 2>&1 && grep -q "ALL OK" $(OUT)/hook-host.txt || { tail -5 $(OUT)/hook-host.txt; exit 1; }
	@echo "hook, host tests: $$(grep -c '^ok' $(OUT)/hook-host.txt) passed"
# the menu package, built and tested against the unit's classes
hmi: $(OUT)/src.ok $(FW)/lsd.jar
	rm -rf $(OUT)/hmi
	$(BASE) -v $(SRC):/src:ro -v $(DL):/dl:ro -v $(OUT):/out -e WLCP_FIRMWARE=$(PROFILE) -e WL_STAMP=$(STAMP) -e ASM_DIR=/dl/asm -e PMCP_EXT_SRC=/dl/aid/ui/src/com/pmcp/ui/ext \
		mibwl bash /src/hmi/build.sh /fw/lsd.jar /out/hmi > $(OUT)/hmi.txt 2>&1 && grep -q WL_BUILD_OK $(OUT)/hmi.txt || { tail -8 $(OUT)/hmi.txt; exit 1; }
	@grep -E "TESTS_PASS|HELPER_PASS" $(OUT)/hmi.txt | sed 's/^/menu package: /'
# the settings page, built and tested the same way; its own folder, so that both can run at the same time
ui: $(DL)/ok port/ui.py test/ui.sh $(FW)/lsd.jar $(wildcard look/*.java)
	rm -rf $(OUT)/ui-src && cp -R $(DL)/aid/ui $(OUT)/ui-src && python3 -I port/ui.py $(OUT)/ui-src
	$(BASE) -v $(OUT)/ui-src:/ui:ro -v $(DL):/dl:ro -v $(OUT):/out mibwl bash /test/ui.sh > $(OUT)/ui.txt 2>&1 && grep -q UI_BUILD_OK $(OUT)/ui.txt || { tail -8 $(OUT)/ui.txt; exit 1; }
	@grep -E "^(UI_HOST|UI_NO|MENU_HOOK)" $(OUT)/ui.txt | sed 's/^/settings page: /'
# the libraries the unit runs are what upstream's source builds for this firmware: built again with its own QNX toolchain
# (bthook/build.sh, image qnx65-armv7-toolchain:8.5, see docs) and compared byte for byte
crosscheck: $(OUT)/lib.ok
	rm -rf $(OUT)/qnx-build
	WLCP_FIRMWARE=$(PROFILE) WLCP_BTSTACK=$(FW)/btstack bash $(SRC)/bthook/build.sh $(OUT)/qnx-build > $(OUT)/crosscheck.txt 2>&1 || { tail -8 $(OUT)/crosscheck.txt; exit 1; }
	for l in $(LIBS); do cmp $(OUT)/qnx-build/$$l $(LIB)/$$l || exit 1; done
	@echo "crosscheck: the four libraries are what upstream's source builds for $(PROFILE)"
thunk: $(OUT)/lib.ok
	$(BASE) -v $(SRC):/src:ro -v $(LIB):/hook:ro -e PROFILE=$(PROFILE) mibdev sh /test/$@.sh > $(OUT)/$@.txt 2>&1 || { tail -8 $(OUT)/$@.txt; exit 1; }
	@echo "$@: passed"
# each level in the unit's real btstack; "old" is the MU1161 library and "changed" a btstack with one
# byte changed: both must be refused
A_log = /hook/libwlcp_bthook.so log
A_probe = /hook/libwlcp_bthook_probe.so probe
A_arm = /hook/libwlcp_bthook_reg.so arm
A_register = /hook/libwlcp_bthook_reg.so register
A_bridge = /hook/libwlcp_bthook_bridge.so bridge
A_old = /old/firmware/MU1161/prebuilt/libwlcp_bthook_bridge.so bridge old
A_changed = /hook/libwlcp_bthook_bridge.so bridge textflip
$(EMU:%=emu-%): emu-%: $(OUT)/lib.ok $(OUT)/btreal
	$(BASE) -v $(LIB):/hook:ro -v $(DL)/wireless:/old:ro -v $(OUT):/out:ro mibdev sh /test/btreal.sh $(A_$*) > $(OUT)/emu-$*.txt 2>&1 || { cat $(OUT)/emu-$*.txt; exit 1; }
	@echo "in the real btstack, $*: $$(grep -E 'passed|refused, nothing' $(OUT)/emu-$*.txt)"

# the arrows over Wi-Fi: messages written by wlcpd's own code, compared with libcpnav's decoder
route: $(OUT)/src.ok $(OUT)/card.ok $(GAUGE)
	$(BASE) -v $(ROOT)/libcpnav:/c:ro -v $(SRC):/src:ro -v $(CARD)/card/templates:/conf:ro -v $(CURDIR)/route:/route:ro -v $(GAUGE):/gauge.jar:ro \
		mibwl sh /test/route.sh > $(OUT)/route.txt 2>&1 && grep -q ROUTE_CHECK_OK $(OUT)/route.txt || { grep -v MIBLogger $(OUT)/route.txt | tail -20; exit 1; }
	@grep ROUTE_CHECK_OK $(OUT)/route.txt
# the car's look: the guard's settings for the receiver, read by the receiver's own code
# the phone courier (ota/): the unit's end in both shells, the relay server's calls on the Mac
ota:
	for s in ksh mksh; do $(DOCKER) -v $(CURDIR)/test:/test:ro -v $(CURDIR)/ota:/ota:ro mibwl sh /test/ota.sh $$s || exit 1; done
	python3 test/relay.py
# the store's unpacker for the unit (ota/unpack.c), built like Doom and run under qemu
UNPACK = $(OUT)/ota/wlcp-unpack
$(UNPACK): ota/unpack.c ota/build-unpack.sh
	mkdir -p $(OUT)/ota
	$(DOCKER) -v $(CURDIR)/ota:/ota:ro -v $(OUT)/ota:/out mibdev sh /ota/build-unpack.sh > $(OUT)/ota/build.txt 2>&1 || { tail -20 $(OUT)/ota/build.txt; exit 1; }
unpack: $(UNPACK) ota/test/unpack.sh
	@$(DOCKER) -v $(CURDIR)/ota:/ota:ro -v $(OUT)/ota:/out:ro mibdev sh /ota/test/unpack.sh > $(OUT)/ota/test.txt 2>&1 || { tail -20 $(OUT)/ota/test.txt; exit 1; }
	@echo "the store's unpacker under qemu, $$(tail -1 $(OUT)/ota/test.txt)"
# the guard's part of the store: the menus' request starts ota.sh apply
ota-guard: $(OUT)/card.ok test/ota-guard.sh
	@for s in ksh mksh; do $(DOCKER) -v $(CURDIR)/test:/test:ro -v $(OUT)/wlcp/payload/bt/wlcp-guard.sh:/guard:ro mibwl sh /test/ota-guard.sh $$s || exit 1; done
# the store's packs (packs/, wireless/ota/README.md) as build/wireless/packs/ID.tar; courier.sh packs publishes them
packs: package $(UNPACK)
	@python3 -I packs/build.py $(ROOT) $(OUT)/packs
# those packs through ota.sh apply on the simulated unit, with the real package's wl.sh
store-sim: store-sim-ksh store-sim-mksh
store-sim-ksh store-sim-mksh: store-sim-%: packs test/store-sim.sh ota/ota.sh
	@$(BASE) -v $(PKG):/pkg:ro -v $(OUT)/packs:/packs:ro -v $(CURDIR)/ota:/ota:ro mibwl sh /test/store-sim.sh $* > $(OUT)/store-sim-$*.txt 2>&1 || { grep -A16 FAIL $(OUT)/store-sim-$*.txt | head -50; tail -3 $(OUT)/store-sim-$*.txt; exit 1; }
	@echo "$$(tail -1 $(OUT)/store-sim-$*.txt)"

look: $(OUT)/card.ok
	$(BASE) -v $(CARD):/card:ro -v $(OUT)/wlcp/payload/bt:/bt:ro mibwl sh /test/look.sh > $(OUT)/look.txt 2>&1 && grep -q LOOK_OK $(OUT)/look.txt || { tail -20 $(OUT)/look.txt; exit 1; }
	@grep LOOK_OK $(OUT)/look.txt
# one jar for the unit: the dial arrows' jar, the wireless menu package, its settings page and the arrows over Wi-Fi
jar: hmi ui $(GAUGE)
	$(BASE) -v $(OUT):/out -v $(CURDIR)/route:/route:ro -v $(GAUGE):/gauge.jar:ro mibdev sh /test/jar.sh > $(OUT)/jar.txt 2>&1 || { cat $(OUT)/jar.txt; exit 1; }
	@tail -1 $(OUT)/jar.txt
# with that jar the dials must behave as with the arrows' own jar (the same two checks, on J9)
J9 = ibm-semeru-runtimes:open-8-jdk-jammy
drive: jar
	for c in "ClusterCheck" "StartOrderCheck /fw/configurationmanager.res" "DriveCheck /t/drive.txt /b/drive" "JarCheck"; do \
		$(DOCKER) -v $(ROOT)/build:/b:ro -v $(OUT):/out:ro -v $(FW):/fw:ro -v $(ROOT)/libcpnav/test:/t:ro $(J9) java -Xverify:all \
			-Xbootclasspath/p:/out/cpnav-cluster-wireless.jar -Xbootclasspath/a:/fw/lsd.jar:/b/cluster/test:/out/jartest cpnav.$$c \
			> $(OUT)/drive.txt 2>&1 || { tail -20 $(OUT)/drive.txt; exit 1; }; echo "combined jar, $$(tail -1 $(OUT)/drive.txt)"; \
	done

# the settings page from that jar in the unit's own App-Connect settings view, with the unit's memory limit
$(FW)/setupview.jar $(FW)/homeview.jar $(FW)/widgetfactory.res:
	@echo "$@ is missing: run make firmware in $(ROOT) again" >&2; exit 1
page: jar $(FW)/setupview.jar $(FW)/widgetfactory.res
	$(DOCKER) -v $(OUT):/out:ro -v $(FW):/fw:ro $(J9) java -Xmx46m -Xverify:all -Xbootclasspath/p:/out/cpnav-cluster-wireless.jar \
		-Xbootclasspath/a:/fw/lsd.jar:/fw/setupview.jar:/out/jartest com.pmcp.ui.SettingsCheck /fw/widgetfactory.res > $(OUT)/page.txt 2>&1 || { tail -20 $(OUT)/page.txt; exit 1; }
	@echo "settings page in the unit's view, $$(tail -1 $(OUT)/page.txt)"

# the NAV, PHONE and MEDIA buttons from that jar, with the unit's own key table, key code and CarPlay state
buttons: jar
	$(DOCKER) -v $(OUT):/out:ro -v $(FW):/fw:ro $(J9) java -Xverify:all -Xbootclasspath/p:/out/cpnav-cluster-wireless.jar -Xbootclasspath/a:/fw/lsd.jar:/out/jartest \
		com.wlcp.hmi.ButtonsCheck /fw/configurationmanager.res > $(OUT)/buttons.txt 2>&1 || { tail -20 $(OUT)/buttons.txt; exit 1; }
	@tail -1 $(OUT)/buttons.txt

# the car-data recorder from that jar with the unit's own listener proxies, and its recording read back (docs/tools.md)
cardata: jar
	$(DOCKER) -v $(OUT):/out:ro -v $(FW):/fw:ro $(J9) java -Xverify:all -Xbootclasspath/p:/out/cpnav-cluster-wireless.jar -Xbootclasspath/a:/fw/lsd.jar:/out/jartest \
		com.wlcp.hmi.CarDataCheck > $(OUT)/cardata.txt 2>&1 || { grep -v "^  ok" $(OUT)/cardata.txt | tail -30; exit 1; }
	@tail -1 $(OUT)/cardata.txt

# the pack store's parked signal (look/CarState.java) from that jar, with the unit's own listener object
carstate: jar test/CarStateCheck.java
	$(DOCKER) -v $(OUT):/out:ro -v $(FW):/fw:ro $(J9) java -Xverify:all -Xbootclasspath/p:/out/cpnav-cluster-wireless.jar -Xbootclasspath/a:/fw/lsd.jar:/out/jartest \
		com.wlcp.look.CarStateCheck > $(OUT)/carstate.txt 2>&1 || { tail -20 $(OUT)/carstate.txt; exit 1; }
	@tail -1 $(OUT)/carstate.txt

# the menu's side of Doom from that jar, with the unit's own touch panel, input manager and key lock
# the home screen of the new look in the unit's own MENU grid view
home: jar $(FW)/homeview.jar $(FW)/widgetfactory.res $(wildcard look/fonts/*.ttf)
	$(DOCKER) -v $(OUT):/out:ro -v $(FW):/fw:ro -v $(CURDIR)/look/fonts:/fonts:ro $(J9) java -Xmx46m -Xverify:all -Xbootclasspath/p:/out/cpnav-cluster-wireless.jar \
		-Xbootclasspath/a:/fw/lsd.jar:/fw/setupview.jar:/fw/homeview.jar:/out/jartest com.pmcp.ui.HomeCheck /fw/widgetfactory.res > $(OUT)/home.txt 2>&1 || { tail -20 $(OUT)/home.txt; exit 1; }
	@echo "home screen in the unit's grid and carousel views, $$(tail -1 $(OUT)/home.txt)"
# desk screenshots (docs/tools.md): the settings and home checks again, their views drawn into build/wireless/shots with the
# skin's own images and fonts from firmware/skin (tools/import-firmware.sh). Not part of check: pictures to look at
SHOT_RUN = $(DOCKER) -v $(OUT):/out -v $(FW):/fw:ro -v $(CURDIR)/look/fonts:/fonts:ro $(J9) java -Xmx384m -Djava.awt.headless=true -Dshots=/out/shots -Dskin=/fw/skin \
	-Xbootclasspath/p:/out/cpnav-cluster-wireless.jar -Xbootclasspath/a:/fw/lsd.jar:/fw/setupview.jar:/fw/homeview.jar:/out/jartest
shots: jar $(FW)/setupview.jar $(FW)/homeview.jar $(FW)/widgetfactory.res $(FW)/skin/images.mcf
	rm -rf $(OUT)/shots && mkdir -p $(OUT)/shots
	$(SHOT_RUN) com.pmcp.ui.SettingsCheck /fw/widgetfactory.res > $(OUT)/shots/page.txt 2>&1 || { tail -20 $(OUT)/shots/page.txt; exit 1; }
	$(SHOT_RUN) com.pmcp.ui.HomeCheck /fw/widgetfactory.res > $(OUT)/shots/home.txt 2>&1 || { tail -20 $(OUT)/shots/home.txt; exit 1; }
	@grep -h "^desk shot" $(OUT)/shots/page.txt $(OUT)/shots/home.txt | sed 's|/out/|build/wireless/|'
$(FW)/skin/images.mcf:
	@echo "$@ is missing: run tools/import-firmware.sh again (it now copies the skin's images and fonts)" >&2; exit 1
newlook: jar test/LookCheck.java $(wildcard look/fonts/*.ttf)
	mkdir -p $(OUT)/newlook
	$(DOCKER) -v $(OUT):/out -v $(FW):/fw:ro -v $(CURDIR)/look/fonts:/fonts:ro $(J9) java -Djava.awt.headless=true -Xverify:all -Xbootclasspath/p:/out/cpnav-cluster-wireless.jar -Xbootclasspath/a:/fw/lsd.jar:/out/jartest \
		com.wlcp.look.LookCheck /out/newlook > $(OUT)/newlook.txt 2>&1 || { tail -20 $(OUT)/newlook.txt; exit 1; }
	@tail -1 $(OUT)/newlook.txt
doom: jar test/DoomCheck.java
	$(DOCKER) -v $(OUT):/out:ro -v $(FW):/fw:ro $(J9) java -Xverify:all -Xbootclasspath/p:/out/cpnav-cluster-wireless.jar -Xbootclasspath/a:/fw/lsd.jar:/out/jartest \
		com.wlcp.hmi.DoomCheck > $(OUT)/doom.txt 2>&1 || { tail -20 $(OUT)/doom.txt; exit 1; }
	@tail -1 $(OUT)/doom.txt

# now playing over Wi-Fi (np/np.c): the library wlcp-guard loads into wlcpd, built and tested under qemu
NPLIB = $(OUT)/np/libwlcp_np.so
$(NPLIB): np/np.c np/test.c np/build.sh
	mkdir -p $(OUT)/np
	$(DOCKER) -v $(CURDIR)/np:/np:ro -v $(OUT)/np:/out mibdev sh /np/build.sh > $(OUT)/np/build.txt 2>&1 || { tail -20 $(OUT)/np/build.txt; exit 1; }
np: $(NPLIB)
	@echo "now playing library, $$(tail -1 $(OUT)/np/build.txt)"

# the project's installer with our pins and settings
$(OUT)/card.ok: $(OUT)/lib.ok port/card.py
	rm -rf $(CARD) $(OUT)/wlcp && cp -R $(SRC) $(CARD)
	python3 -I port/card.py $(CARD) $(FW)/btstack $(LIB)
	WLCP_FIRMWARE=$(PROFILE) WLCP_STAMP=$(STAMP) python3 -I $(CARD)/card/gen_wlcp.py $(OUT)/wlcp
	touch $@
# its own tests (they want a git work tree): the short run; card-full takes about 5 minutes
card-quick card-full: card-%: $(OUT)/card.ok
	$(BASE) -v $(CARD):/card:ro mibwl bash /test/card.sh $(if $(filter quick,$*),--quick) /usr/bin/ksh /usr/bin/mksh > $(OUT)/card-$*.txt 2>&1 \
		|| { grep -A4 FAIL $(OUT)/card-$*.txt | cut -c1-300; tail -3 $(OUT)/card-$*.txt; exit 1; }
	@echo "installer, $* tests: $$(tail -2 $(OUT)/card-$*.txt | tr '\n' ' ')"

# what wireless/unit.sh copies to the unit
PKG = $(OUT)/package
# crosscheck and the emu- levels first: level/VERIFIED names the four libraries the build vouches for (wl.sh install keeps the
# level for them): upstream's source builds them byte for byte, and every level passed in the unit's real btstack
package: $(OUT)/card.ok jar unit/wl.sh $(NPLIB) $(wildcard look/fonts/*.ttf) crosscheck $(EMU:%=emu-%)
	rm -rf $(PKG) && mkdir -p $(PKG)/level $(PKG)/wlcp
	cp unit/wl.sh $(PKG)/ && cp $(OUT)/cpnav-cluster-wireless.jar $(PKG)/ && cp $(GAUGE) $(PKG)/cpnav-cluster-cable.jar
	cp $(LIB)/libwlcp_bthook.so $(LIB)/libwlcp_bthook_probe.so $(LIB)/libwlcp_bthook_reg.so $(NPLIB) $(PKG)/level/
	cp -R $(OUT)/wlcp/wlcp.sh $(OUT)/wlcp/bin $(OUT)/wlcp/payload $(PKG)/wlcp/
	mkdir -p $(PKG)/fonts && cp look/fonts/wlcp-*.ttf $(PKG)/fonts/
	mkdir -p $(PKG)/licenses && cp $(SRC)/LICENSE $(SRC)/NOTICE $(SRC)/airplayd/LICENSES/LGPL-2.1.txt $(SRC)/pairing/vendor/libsodium-LICENSE \
		$(SRC)/audio/vendor/opus-COPYING $(SRC)/audio/vendor/faad2-COPYING look/fonts/LICENSE-Phosphor look/fonts/LICENSE-Fredoka look/fonts/LICENSE-Orbitron $(PKG)/licenses/
	cd $(PKG) && printf '%s.%s.%s.%s\n' $$(shasum level/libwlcp_bthook.so level/libwlcp_bthook_probe.so level/libwlcp_bthook_reg.so \
		wlcp/payload/bt/libwlcp_bthook_bridge.so | cut -d' ' -f1) > level/VERIFIED
	cd $(PKG) && find . -type f ! -name SHA1SUMS | sed 's|^\./||' | sort | xargs shasum > SHA1SUMS
verified: package
# install, every level, off, remove, on a simulated unit
sim: sim-ksh sim-mksh
sim-ksh sim-mksh: sim-%: package
	$(BASE) -v $(PKG):/pkg:ro mibwl sh /test/sim.sh $* > $(OUT)/sim-$*.txt 2>&1 || { grep -A8 FAIL $(OUT)/sim-$*.txt | head -40; tail -3 $(OUT)/sim-$*.txt; exit 1; }
	@echo "simulated unit, $*: $$(tail -1 $(OUT)/sim-$*.txt)"

# the rescue SD card (wireless/rescue-card.sh) on the same simulated unit
rescue: rescue-ksh rescue-mksh
rescue-ksh rescue-mksh: rescue-%: package rescue/custom.sh
	$(BASE) -v $(PKG):/pkg:ro -v $(CURDIR)/rescue:/rescue:ro mibwl sh /test/rescue.sh $* > $(OUT)/rescue-$*.txt 2>&1 || { grep -A15 FAIL $(OUT)/rescue-$*.txt | head -40; tail -3 $(OUT)/rescue-$*.txt; exit 1; }
	@echo "rescue card, $*: $$(tail -1 $(OUT)/rescue-$*.txt)"

# the update SD card (wireless/update-card.sh) on the same simulated unit, with the real arrows installer
update: update-ksh update-mksh
update-ksh update-mksh: update-%: package update/custom.sh rescue/custom.sh
	$(BASE) -v $(PKG):/pkg:ro -v $(CURDIR)/rescue:/rescue:ro -v $(CURDIR)/update:/update:ro -v $(ROOT)/build/package/mod:/mod:ro -v $(ROOT)/doom:/doom:ro mibwl sh /test/update.sh $* > $(OUT)/update-$*.txt 2>&1 || { grep -A15 FAIL $(OUT)/update-$*.txt | head -60; tail -3 $(OUT)/update-$*.txt; exit 1; }
	@echo "update card, $*: $$(tail -1 $(OUT)/update-$*.txt)"

mac: package
	sh test/mac.sh > $(OUT)/mac.txt 2>&1 || { grep -A15 FAIL $(OUT)/mac.txt | head -40; tail -3 $(OUT)/mac.txt; exit 1; }
	@echo "unit.sh from this Mac: $$(tail -1 $(OUT)/mac.txt)"

clean:
	rm -rf $(SRC) $(LIB) $(CARD) $(PKG) $(OUT)/wlcp $(OUT)/*.ok $(OUT)/*.txt $(OUT)/hmi $(OUT)/ui $(OUT)/ui-src $(OUT)/btreal $(OUT)/jartest $(OUT)/*.jar
