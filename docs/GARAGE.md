# The Home Assistant button

Wayside can show one button on the car's home and driving screens that calls a Home Assistant webhook. Use it for a garage
door, a gate or anything else. The phone holds no Home Assistant sign-in, only this one address.

1. In Home Assistant, create an automation with this YAML. Replace the webhook ID with a long random one, and the entity
   with yours.

```yaml
alias: "Wayside: garage button"
description: Opens or closes the garage from the car
triggers:
  - trigger: webhook
    webhook_id: REPLACE_WITH_A_LONG_RANDOM_ID
    allowed_methods:
      - POST
    local_only: false
conditions: []
actions:
  - action: cover.toggle
    target:
      entity_id: cover.your_garage_door
mode: single
max_exceeded: silent
```

2. In Wayside on the phone, open *Settings > Home Assistant button* and enter
   `https://your-home-assistant-address/api/webhook/your-id`.

The first tap arms the button and the second one sends it. You can switch the second tap off.

**Treat the address like a key.** Anyone who has it can open the door. Wayside leaves it out of backups and reports, and
refuses plain `http` for internet addresses.

"Sent" means Home Assistant answered. It answers the same way for an ID it doesn't know, so test the button once while you
can see the door.
