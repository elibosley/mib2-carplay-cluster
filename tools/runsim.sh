#!/bin/ksh
# usage: runsim.sh <scenario> <harness dir> <card dir>
scenario=$1 H=$2 CARD=$3
SIM=$H/run-$scenario; rm -rf $SIM; mkdir -p $SIM/media/apps $SIM/media/backup/logs $SIM/media/common/tools $SIM/navdb/database $SIM/navdb/truffles $SIM/navdb/speech
touch $SIM/mounted; echo /dev/mnand0t178.8 > $SIM/devname
[ "$scenario" = wrongdev ] && echo /dev/mnand0t177.1 > $SIM/devname
cp $CARD/common/tools/finalScriptSequence.sh $SIM/media/common/tools/
for a in aio_generic wlan aio_special backup addfec navon setreg setlang carp; do
  printf '#!/bin/ksh\necho "stub %s $*" >> "$SIM/calls"\nexit 0\n' $a > $SIM/media/apps/$a; chmod +x $SIM/media/apps/$a
done
sed "s#^NAVDIR=.*#NAVDIR=\"$SIM/navdb\"#" $CARD/apps/navdbfmt > $SIM/media/apps/navdbfmt; chmod +x $SIM/media/apps/navdbfmt
export SIM SCENARIO=$scenario SIMBIN=$H/bin LOG=$SIM/mib.log TEE=tee TRAINVERSION=MHI2_ER_VWG11_K3342_1 ME=RCC DIAG_TIMEOUT=2
cd $H/bin
PATH="$H/bin:$PATH" /bin/ksh $SIM/media/common/tools/finalScriptSequence.sh 32 $SIM/media > $SIM/stdout 2>&1
echo "== $scenario: exit $?"
grep -h -E "FAILED|RETURNED navdbfmt|START navdbfmt|SKIPPED|SAVED|VERIFY|RETURNED carp" $SIM/media/backup/logs/final-coding-*.log | sed 's/^.*UTC 2026 //'
grep -E "umount|mkqnx6fs|mount -t" $SIM/calls | sed 's/^/   call: /'
grep "navdbfmt:" $SIM/mib.log | sed 's/^/   log: /'
echo "   navdb now: $(ls -A $SIM/navdb | tr '\n' ' ')  mounted=$([ -f $SIM/mounted ] && echo yes || echo no)"
ls $SIM/media/backup/logs | grep -c '^diag-' | sed 's/^/   diag files: /'
