# Build, test and package the add-on. Everything runs in the mibdev Docker image
# (docker/Dockerfile) without network access. Firmware files come from the M.I.B. backup:
#   make firmware BACKUP=/Volumes/MIB2/backup/MU1427-MHI2_ER_VWG11_K3342_1-AW7-MON04.11.1600063401
IMAGE ?= mibdev
DOCKER = docker run --rm --network none
# IBM's J9, the make of the unit's Java machine; this version is much newer than the unit's
J9 ?= ibm-semeru-runtimes:open-8-jdk-jammy
FW = $(CURDIR)/firmware
OUT = $(CURDIR)/build
FORK = $(CURDIR)/third_party/mib2-android-auto-vc

.PHONY: all image firmware lib lib-test real-test cluster drive package sim check card clean

all: check

image:
	docker build -t $(IMAGE) docker

firmware:
	IMAGE=$(IMAGE) sh tools/import-firmware.sh "$(BACKUP)" $(FW)

$(FW)/lsd.jar $(FW)/configurationmanager.res $(FW)/lsd.sh.stock $(FW)/iap2.cfg $(FW)/bin/ipod-transport-usbdevice.so:
	@echo "$@ is missing: run make firmware BACKUP=<M.I.B. backup folder>" >&2; exit 1

$(FORK)/src:
	git submodule update --init third_party/mib2-android-auto-vc

# libcpnav.so for the MMX (QNX 6.5, ARMv7)
lib:
	$(DOCKER) -v $(CURDIR)/libcpnav:/c $(IMAGE) sh /c/build.sh

lib-test:
	$(DOCKER) -v $(CURDIR)/libcpnav:/c:ro $(IMAGE) sh /c/test.sh

# libcpnav.so inside the unit's own iAP2 driver and transport (qemu-arm), against a pretend iPhone
real-test: lib $(FW)/iap2.cfg $(FW)/bin/ipod-transport-usbdevice.so
	mkdir -p $(OUT)
	$(DOCKER) -v $(CURDIR)/libcpnav:/c:ro -v $(FW):/fw:ro -v $(OUT):/out $(IMAGE) sh /c/test-real.sh

# cluster jars, host tests and the stock-compatibility checks
cluster: $(FW)/lsd.jar $(FW)/configurationmanager.res $(FORK)/src
	mkdir -p $(OUT)/cluster
	$(DOCKER) -v $(FORK):/fork:ro -v $(FW):/lsd:ro -v $(CURDIR)/cluster:/c:ro -v $(OUT)/cluster:/out \
		$(IMAGE) sh /c/build-cluster.sh

# the cluster jar on J9, in front of the unit's classes as lsd.sh puts it there: the cluster
# checks, then the drive that real-test recorded, through to the cluster
J9RUN = $(DOCKER) -v $(OUT):/out:ro -v $(FW):/lsd:ro -v $(CURDIR)/libcpnav/test:/t:ro $(J9) java -Xverify:all \
	-Xbootclasspath/p:/out/cluster/cpnav-cluster-full.jar -Xbootclasspath/a:/lsd/lsd.jar:/out/cluster/test
drive: real-test cluster
	for c in "ClusterCheck" "StartOrderCheck /lsd/configurationmanager.res" "DriveCheck /t/drive.txt /out/drive"; do \
		$(J9RUN) cpnav.$$c > $(OUT)/j9.txt 2>&1 || { cat $(OUT)/j9.txt; exit 1; }; tail -1 $(OUT)/j9.txt; \
	done

package: lib cluster $(FW)/lsd.sh.stock
	sh tools/package.sh

# the installer on a simulated unit, under dash, bash and two pdksh descendants (mksh, posh)
sim: package
	for s in dash bash mksh posh; do \
		$(DOCKER) -v $(OUT)/package:/pkg:ro -v $(FW)/bin:/bins:ro -v $(FW):/lsdsrc:ro \
			-v $(CURDIR)/installer/sim:/sim:ro -v $(CURDIR)/tools:/tools:ro $(IMAGE) sh /sim/run.sh $$s > $(OUT)/sim-$$s.txt 2>&1; rc=$$?; \
		grep -E "FAIL|checks" $(OUT)/sim-$$s.txt; [ $$rc = 0 ] || exit 1; \
	done

check: lib-test drive sim

# make card CARD=/Volumes/MIB2
card: package
	sh tools/to-card.sh "$(CARD)"

clean:
	rm -rf $(OUT) libcpnav/build
