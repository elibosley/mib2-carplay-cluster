#!/bin/sh
# SSH to the head unit (MMX) with the options its OpenSSH 5.2 needs from a current Mac.
#
#   tools/unit-ssh.sh setup /Volumes/<card>   make ~/.ssh/mib2_rsa if missing and put its public
#                                             key where M.I.B.'s Install SSHD looks for it
#                                             (Custom/id_rsa.pub on the card)
#   tools/unit-ssh.sh usb [command]           172.16.250.248: USB network adapter in the car
#   tools/unit-ssh.sh wifi [command]          10.173.189.1: the car's own hotspot
#   tools/unit-ssh.sh <address> [command]     any other address (the unit as a Wi-Fi client)
#
# The unit's host key is kept apart from your other hosts, in ~/.ssh/known_hosts_mib2.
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
    usb) HOST=172.16.250.248 ;;
    wifi) HOST=10.173.189.1 ;;
    ''|-h|--help) sed -n '2,12p' "$0"; exit 0 ;;
    *) HOST=$1 ;;
esac
shift
[ -f "$KEY" ] || { echo "unit-ssh: no $KEY; run: tools/unit-ssh.sh setup /Volumes/<card>" >&2; exit 1; }
exec ssh -i "$KEY" -o IdentitiesOnly=yes \
    -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa \
    -o UserKnownHostsFile="$HOME/.ssh/known_hosts_mib2" -o ConnectTimeout=10 \
    root@"$HOST" "$@"
