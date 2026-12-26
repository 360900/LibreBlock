#
# LibreBlock
# Copyright (C) 2026 LibreBlock contributors
#
# This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
#
# This software is not affiliated with Mojang AB, the original developer of Minecraft.
#
# error_option [ARGUMENT...]: the option that has Java write its own crash file into the folder of the crash reports, which the client closes to other users.
# ARGUMENT: those of the client, --home moves the folder. Without such a folder Java writes into the current one.
error_option () {
    case $(uname) in
        Linux)
            case ${XDG_DATA_HOME:-} in
                /*) home=$XDG_DATA_HOME/libreblock ;;
                *) home=$HOME/.local/share/libreblock ;;
            esac ;;
        Darwin) home="$HOME/Library/Application Support/LibreBlock" ;;
        *) home=$HOME/.libreblock ;;
    esac
    previous=
    for argument do
        [ "$previous" != --home ] || home=$argument
        case $argument in --home=*) home=${argument#--home=} ;; esac
        previous=$argument
    done
    case $home in *[\"\\%]*|*"
"*) return 0 ;; esac # quotes for the start script, and Java puts the process id at a percent sign
    printf '%s\n' "\"-XX:ErrorFile=$home/crash-reports/hs_err_pid%p.log\""
}
