import sys
path, sha, size = sys.argv[1], sys.argv[2], sys.argv[3]
data = open(path, 'rb').read()
assert data.count(b'\r\n') == data.count(b'\n'), 'expected CRLF only'
old = b'[RCC\\ifs-root\\21\\default\\Application]\r\n# Always force updating ifs-root.ifs\r\ncheckUpdate = "true"\r\n'
new = (b'[RCC\\ifs-root\\21\\default\\Application]\r\n'
       b'# Forced ifs-root update disabled 2026-12-16: the unit already runs 9378.\r\n'
       b'# With checkIfNotEqual it is now flashed only if the installed version differs.\r\n'
       b'#checkUpdate = "true"\r\n')
assert data.count(old) == 1, 'ifs-root block not found exactly once'
data = data.replace(old, new)
assert b'[AIOFinal' not in data
trigger = (
    '#############################################################################\r\n'
    '#\r\n'
    '# Final script trigger (2026-12-16): one small file that is always copied, so\r\n'
    '# the update still runs the final script when every firmware part matches.\r\n'
    '# Same pattern as the M.I.B. Launcher card.\r\n'
    '#\r\n'
    '#############################################################################\r\n'
    '\r\n'
    '[AIOFinal]\r\n'
    'VendorInfo = "MIBonk"\r\n'
    'DeviceDescription = "AIO final script trigger"\r\n'
    'DownloadGroup = "AIOFinal"\r\n'
    '\r\n'
    '[AIOFinal\\version\\0\\default\\File]\r\n'
    'checkUpdate = "true"\r\n'
    'CheckSumSize = "524288"\r\n'
    f'CheckSum = "{sha}"\r\n'
    f'FileSize = "{size}"\r\n'
    'Version = "1"\r\n'
    'Source = "../../AIOFinal"\r\n'
    'Destination = "/HBpersistence/SWDL/Log/service/AIOFinal"\r\n'
    'DisplayName = "AIO final script trigger"\r\n'
    'DeleteDestinationDirBeforeCopy = "false"\r\n'
    'UpdateOnlyExisting = "false"\r\n'
    '\r\n').encode()
assert data.endswith(b'\r\n\r\n')
data = data + trigger
open(path, 'wb').write(data)
print('ok', len(data))
