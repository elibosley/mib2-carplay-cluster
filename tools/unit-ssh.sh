#!/bin/sh
# Log in to the head unit (MMX) from a Mac.
#
#   tools/unit-ssh.sh setup /Volumes/<card>   make ~/.ssh/mib2_rsa if missing and put its public
#                                             key where M.I.B.'s Install SSHD looks for it
#                                             (Custom/id_rsa.pub on the card)
#   tools/unit-ssh.sh usb                     telnet to 172.16.250.248: USB network adapter in
#                                             the car. The unit's firewall lets only telnet in on
#                                             that link, not SSH. Log in as root with the root
#                                             password (M.I.B. -> CONFIG -> Set root password).
#                                             Needs telnet: brew install telnet
#   tools/unit-ssh.sh wifi [command]          SSH to 10.173.189.1: the car's own hotspot, the only
#                                             Wi-Fi link M.I.B.'s Install SSHD opens
#   tools/unit-ssh.sh <address> [command]     SSH to any other address
#
# The unit's firewall drops every incoming connection when the unit has joined another
# network (for example an iPhone hotspot), so neither works that way.
#
# SSH uses the options the unit's OpenSSH 5.2 needs; its host key is kept apart from your
# other hosts, in ~/.ssh/known_hosts_mib2.
set -eu
KEY=$HOME/.ssh/mib2_rsa
case "${1:-}" in
    setup)
        CARD=${2:?usage: unit-ssh.sh setup /Volumes/<card>}
        [ -d "$CARD/mod/sshd" ] || { echo "unit-ssh: $CARD has no mod/sshd (not the M.I.B. card?)" >&2; exit 1; }
        if [ ! -f "$KEY" ]; then
            mkdir -p "$HOME/.ssh"
            # RSA: the unit's OpenSSH 5.2 knows no newer key type
            ssh-keygen -q -t rsa -b 3072 -N '' -C mib2-head-unit -f "$KEY"
            echo "unit-ssh: made $KEY"
        fi
        mkdir -p "$CARD/Custom"
        COPYFILE_DISABLE=1 cp -X "$KEY.pub" "$CARD/Custom/id_rsa.pub"
        rm -f "$CARD/Custom/._id_rsa.pub"
        echo "unit-ssh: public key on the card as Custom/id_rsa.pub"
        exit 0 ;;
    usb)
        command -v telnet > /dev/null || { echo "unit-ssh: no telnet; run: brew install telnet" >&2; exit 1; }
        exec telnet 172.16.250.248 ;;
    wifi) HOST=10.173.189.1 ;;
    ''|-h|--help) sed -n '2,20p' "$0"; exit 0 ;;
    *) HOST=$1 ;;
esac
shift
[ -f "$KEY" ] || { echo "unit-ssh: no $KEY; run: tools/unit-ssh.sh setup /Volumes/<card>" >&2; exit 1; }
exec ssh -i "$KEY" -o IdentitiesOnly=yes \
    -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa \
    -o UserKnownHostsFile="$HOME/.ssh/known_hosts_mib2" -o ConnectTimeout=10 \
    root@"$HOST" "$@"
