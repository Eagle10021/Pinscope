# Node-RED link

Pinscope can stream what the board does to a Node-RED flow and take commands back. It works the same on the
Android app and on the desktop app. The link is a WebSocket that Pinscope opens to Node-RED; every message is
one line of JSON text.

## Set up

1. In Node-RED, import `tools/node-red/pinscope-flow.json` (Menu > Import). It has a WebSocket listener on
   `/pinscope`, debug nodes for what arrives, and buttons that send commands. Deploy it.
2. In Pinscope open **Bench > Node-RED**. It looks for Node-RED on this computer and the local network by itself (Find Node-RED, or leave the address empty and switch it on). To type an address, a name or IP is enough (`laptop`, `192.168.1.10`); `ws://<address>:1880/pinscope` also works
   and switch it on. On the same computer use `ws://localhost:1880/pinscope`. Over Tailscale use the machine
   name. Pinscope reconnects by itself and remembers the address.
3. Connect the board on the Bench as usual. Serial mode forwards what the sketch prints. Firmata mode also
   forwards pin and analog changes and accepts pin commands.

## Sent by Pinscope

Every message has `type` and `t` (milliseconds since 1970).

| type | fields | when |
|---|---|---|
| `hello` | `app`, `platform` (`android` or `linux`), `version`, `board`, `mode` | the link opens |
| `status` | `state` (`connected`, `connecting`, `found`, `asking`, `failed`, `none`), `board`, `mode`, `baud`, `message` | the board connection changes |
| `serial` | `line` | the board printed a line (Serial mode) |
| `pin` | `pin`, `mode`, `value` | a digital, PWM or servo pin changed (Firmata mode) |
| `analog` | `pin`, `channel`, `value` (0 to 1023), `volts` | an analog reading changed (Firmata mode) |
| `upload` | `state` (`running`, `done`, `failed`), `name`, `progress`, `bytes`, `message` | a sketch upload moves on |
| `scope` | `rateHz`, `triggered`, `min`, `max`, `mean`, `samples` | each fast-scope capture, at most twice a second |
| `ack` | `cmd`, `ok`, `id`, `message` | a command was handled |

## Accepted by Pinscope

Send a JSON object with `cmd`. An optional `id` comes back in the `ack`.

| cmd | fields | does |
|---|---|---|
| `digitalWrite` | `pin`, `value` (0 or 1) | sets an output pin |
| `analogWrite` | `pin`, `value` (0 to 255) | sets a PWM duty |
| `servo` | `pin`, `angle` (0 to 180) | moves a servo |
| `pinMode` | `pin`, `mode` (`input`, `pullup`, `output`, `pwm`, `analog`, `servo`) | changes a pin's mode |
| `serial` | `text`, `ending` (default a newline) | sends text to the board |
| `reset` | | resets the board |
| `connect`, `disconnect` | | connects or releases the board |

The pin commands need the board in Firmata mode (Bench > Pins).

## Example: dashboard fed by a phone

The CST8227 climate dashboard listens on the same path. A Mega that prints one JSON line per second can be
plugged into a phone or tablet running Pinscope; the phone forwards each line and the dashboard fills in over
Wi-Fi, with no USB cable to the laptop.

## If it will not connect

- Node-RED must be running with the Pinscope flow deployed (`tools/node-red/pinscope-flow.json`, or the CST8227 flow, which has the same `/pinscope` input).
- From another device, a firewall on the Node-RED computer is the usual cause. On Linux with ufw, run this on that computer once (use your own network in place of `10.70.0.0/16`; Pinscope shows the right line in Bench > Node-RED when it cannot connect):

  ```
  sudo ufw allow from 10.70.0.0/16 to any port 1880 proto tcp
  ```

  Over Tailscale: `sudo ufw allow in on tailscale0 to any port 1880 proto tcp`.
- A board only appears in the data when the Bench is connected to it, or when the simulator is running a sketch that prints.
