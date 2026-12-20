"""hmi.py <source tree>: the menu package against the MU1427 classes: four renamed methods and the firmware pins. Run once on a clean tree."""
import sys, os, re
root = sys.argv[1]+'/hmi/'
def ed(f, *rs):
    p = root+f; t = open(p).read()
    for a,b in rs:
        n = t.count(a)
        if n == 0: raise SystemExit('not found in %s: %s' % (f,a))
        t = t.replace(a,b)
    open(p,'w').write(t)
names = [('getLastConnectionMethod','getLastconnectionmode'),('setLastConnectionMethod','setLastconnectionmode'),('setBlacklisted','setIsblacklisted'),('isBlacklisted','isIsblacklisted')]
for f in ('src/com/wlcp/hmi/ConsentList.java','src/com/wlcp/hmi/FactorySi.java','test/com/wlcp/hmi/TestWl.java'):
    p = root+f; t = open(p).read()
    for a,b in names: t = re.sub(r'\b%s\b' % a, b, t)
    open(p,'w').write(t)
ed('src/com/wlcp/hmi/Identity.java',('cacbcf7a38b189d3','3980ad4e7a8bc6bf'))
t = open(root+'patcher/PatchSiHook.java').read()
old = re.search(r'79d33982[0-9a-f]{56}', t).group(0)
ed('patcher/PatchSiHook.java',(old,'9337cdd7db749f132fd05b67cb40accb86f813329858aae8117b91d633f49cf9'),('79d33982','9337cdd7'))
ed('build.sh',(old,'9337cdd7db749f132fd05b67cb40accb86f813329858aae8117b91d633f49cf9'),
   ('"a0cc737ce40cf0ef95127fd9bf6d3c21a8ca2edeffe815a5d1adbbd2ae0f2599\n573b603a0b79b6c150d6c4363d5db2f9a1b644b21f81ab4a2329d5cdda0f1576"','"cf3895d8ce1f2524eba1aa07666449d3afd3b91e58e128bb4ccf34a89fe7c448"'),
   ('MHI2_ER_VWG13_P4512_1; FW_MU=1161','MHI2_ER_VWG11_K3342_1; FW_MU=1427'),
   ('# MU1161 (MHI2_ER_VWG13_P4512, MU 1161): the converted lsd.jxe images pinned by the sister project\'s\n# scripts/profile.py (lsd_jar_sha256 of profile MU1161, commit 91d7f2c). The patcher also pins the one class it reads.',
    '# MU1427 (MHI2_ER_VWG11_K3342, MU 1427): the converted lsd.jxe of that firmware. The patcher also pins the one class it reads.'))
ed('test/com/wlcp/hmi/TestWl.java',('        boolean loggerSet = false;\n','        // MU1427: DeviceASLExtended.setLastconnectionmode goes through the global property accessor; one without a target is enough here\n        Class<?> gp = de.vw.mib.asl.internal.smartphoneintegration.common.SmartPhoneIntegrationGlobalProperyAccessor.class;\n        java.lang.reflect.Field gi = gp.getDeclaredField("instance");\n        gi.setAccessible(true);\n        gi.set(null, unsafe.allocateInstance(gp));\n        boolean loggerSet = false;\n'))
# the turn arrows over Wi-Fi start with the menu package; by name, so that each builds without the other
ed('src/com/wlcp/hmi/WlHook.java',("""            WlRuntime.instance().attach();
        } catch (Throwable t) {
            // nothing may reach the HMI
        }
""","""            WlRuntime.instance().attach();
        } catch (Throwable t) {
            // nothing may reach the HMI
        }
        try {
            Class.forName("cpnav.WirelessRoute").getMethod("start", new Class[0]).invoke(null, new Object[0]);
        } catch (Throwable t) {
            // not in this jar, or failed: no arrows over Wi-Fi
        }
"""))
for d,_,fs in os.walk(root):
    for f in fs:
        if f.endswith(('.java','.sh')):
            p = os.path.join(d,f); t = open(p).read(); n = t.replace('lsd-mu1161.jar','lsd.jar').replace('MU1161','MU1427')
            if n != t: open(p,'w').write(n)
