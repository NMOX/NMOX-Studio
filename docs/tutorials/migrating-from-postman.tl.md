# Tutorial: Paglipat mula sa Postman (at Insomnia, at ang browser)

<!-- languages -->
[English](migrating-from-postman.md) · [Español](migrating-from-postman.es.md) · [Français](migrating-from-postman.fr.md) · [Deutsch](migrating-from-postman.de.md) · [Русский](migrating-from-postman.ru.md) · [Українська](migrating-from-postman.uk.md) · [Polski](migrating-from-postman.pl.md) · [Português (Brasil)](migrating-from-postman.pt.md) · [Bahasa Indonesia](migrating-from-postman.id.md) · **Filipino** · [Tiếng Việt](migrating-from-postman.vi.md) · [简体中文](migrating-from-postman.zh.md) · [हिन्दी](migrating-from-postman.hi.md) · [עברית](migrating-from-postman.he.md) · [العربية](migrating-from-postman.ar.md)
<!-- /languages -->

Binabasa ng Studio ng API ang mga file na mayroon ka na: collection o
environment ng Postman, export ng Insomnia v4 (isinasalin ang estruktura
ng workspace at ang `{{ _.templates }}`), HAR capture mula sa devtools,
curl command, file na `.http`, spec ng OpenAPI.
Dinadala ng gabay na ito ang isang tunay na export ng Postman mula simula
hanggang wakas, at sinasabi nang tahasan kung ano ang nakakatawid at kung
ano ang hindi. Ang iisang bagay na sadyang ginagawa ng NMOX Studio sa ibang
paraan: **ang credential na nakikilala ng import ay napupunta sa keychain
ng iyong OS, hindi sa file na iko-commit mo** — at anumang hindi nakatawid
nang buo ay nakalista sa isang ulat ng import na nananatiling bukas
hanggang isara mo ito.

![Studio ng API, kung saan dumadapo ang mga import: ang puno ng collection, isang request na naipadala, at ang marka nito sa security header](../images/tl/api-studio.png)

## Bago magsimula

[I-install ang NMOX Studio](../quickstart.tl.md#1-install-one-minute) kung
hindi mo pa nagagawa: isang minuto, sa macOS, Windows o Linux.

I-export ang iyong collection mula sa Postman: collection ▸ … ▸ Export ▸
**Collection v2.1**. (Tinatanggihan ang export na v1, at sinasabi kung paano
ito aayusin — i-export muli bilang v2.1.) Hiwalay na ini-export ang mga
environment at ini-import sa **Mag-import… ▸ Postman Environment…** —
pumapasok ang mga payak na halaga, napipili ang environment pagdating na
pagdating nito, pinagsasama ang mga import na may parehong pangalan nang
hindi pinapatungan ang naitakda mo na, at ang halagang minarkahan ng Postman
bilang *secret*, o mukhang credential ang pangalan, ay nagiging sikretong
variable: napupunta ang halaga nito sa keychain ng iyong system, at pangalan
lang nito ang nananatili sa `.nmoxapi.json` na maaaring i-commit.

## Mga hakbang

1. **Buksan muna ang iyong repository** ([paano](../quickstart.tl.md#2-open-your-project-one-minute)).
   Itinatago ng Studio ng API ang workspace nito sa iisang file,
   `.nmoxapi.json`, sa pinakaitaas ng proyektong nakabukas, kaya kasama
   ito ng repository saan man mapunta. Kapag walang nakabukas na proyekto,
   ang file ay ang `.nmoxapi.json` sa iyong home folder — ibang workspace
   kaysa sa makikita mo kapag may nakabukas nang proyekto. Kaya mag-import
   pagkatapos mong buksan ang repository, hindi bago.

2. **Buksan ang Studio ng API** (⌥⌘8 sa macOS, Ctrl+Alt+8 sa Windows at
   Linux) at pindutin ang **Mag-import… ▸ Postman Collection…**. Piliin
   ang iyong na-export na `.json`.

3. **Basahin ang ulat ng import.** Kung may anumang hindi nakatawid nang
   buo, inililista ito ng isang dialog, tig-isang linya, at nananatili ito
   hanggang isara mo; inilalagay ng **Kopyahin** ang listahan sa iyong
   clipboard.

4. **Suriin ang dumating.** Iniingatan ng mga folder ang kanilang
   pagkakakilanlan bilang mga pangalang “Folder / Request”, gaano man
   kahaba. Ang mga `{{variables}}` ng Postman ay ini-import *nang
   literal* — iyon mismo ang syntax ng Studio ng API. Sumasama ang mga
   variable ng collection sa iyong aktibong environment. Kung may ibang
   halaga na ang environment na iyon para sa isa sa mga pangalang iyon
   (nagsisimula ang bagong workspace na nakatakda ang `base_url` sa
   `http://localhost:3000`), walang pinapatungan: napupunta ang mga
   variable ng collection sa sarili nilang environment, na ipinangalan sa
   collection at napili na, at sinasabi iyon ng ulat. Nagiging `{{id}}`
   ang mga path variable na `:id`, dala ang halagang hawak ng Postman para
   sa mga ito.

5. **Tingnan ang tab na Auth ng request na may bearer token.** *Naroroon*
   ang token — ngunit pumasok ito sa field ng Auth na nasa keychain, hindi
   sa hilera ng header, itinago man ito ng Postman sa tab nitong
   Authorization o bilang header na `Authorization: Bearer …` o `Basic …`.
   Wala sa `.nmoxapi.json` ang token na iyon. Wala rin doon ang API key:
   pumapasok ang API-key auth ng Postman bilang hilera ng header o ng query
   na nagpapadala ng sikretong variable, at nasa keychain ang mismong key.
   Isang uri ng credential ang nasa file pa rin, at pinapangalanan ito ng
   ulat: ang header na `Authorization` sa scheme na hindi Bearer o Basic ay
   nananatiling payak na hilera. Ang variable na mukhang credential ang
   pangalan (`api_key`, `authToken`) ay hindi nananatili sa file: nagiging
   sikretong variable ito, nasa keychain ang halaga at pangalan lang ang
   nasa `.nmoxapi.json`, at inililista rin ang mga ito ng ulat. Ipinapakita
   ng **Mga Variable…** ang mga ito nang nakatago ang halaga, may checkbox
   na **Sikreto** sa bawat hilera. Basahin ang ulat bago mo i-commit ang
   file. Sa unang pagkakataong magpapadala ang isang kahilingan ng sikretong
   variable sa isang host, itinatanong ng Studio ng API kung doon nga ito
   nararapat, at tinatandaan ang oo para sa host na iyon.

6. **Tingnan ang tab na Mga Test.** Ang mga nakahandang check ng Postman
   — ang status code ay N, mas mababa sa N ang response time, may
   naroong header, naglalaman ng isang string ang body — ay nagiging mga
   hilera roon, at tumatakbo sa bawat pindot ng Ipadala. Walang ibang
   script na pinapatakbo: walang sandbox ng Postman dito. Sinasabi ng
   ulat kung ilang check ang naisalin at pinapangalanan ang bawat
   request na hindi naisalin ang script. Ang linyang nagtatago ng
   simpleng halaga mula sa sagot para sa mga susunod na request, gaya ng
   `pm.environment.set("token", json.token)`, ay nagiging hilera sa tab
   na **Itago**.

7. **Mag-import ng capture ng browser.** Sa tab na Network ng devtools,
   “Save all as HAR”, saka **Mag-import… ▸ HAR capture…**. Ang iyong
   trapiko ng XHR/fetch lamang ang ini-import (ang mga asset ng pahina ay
   binibilang nang malakas), inaalis ang mga session cookie — credential
   ang nahuling cookie — at ang naitalang `Authorization` ay inililipat sa
   keychain (Bearer/Basic) o inaalis at binibilang (anumang malabo).

8. **Ipadala ang isa.** Pumili ng na-import na request at pindutin ang
   **Ipadala** — at basahin ang marka ng security header sa tab na
   Mga Pamantayan habang naroon ka. Para ituon ang parehong mga request sa
   ibang server, nagdaragdag ng environment ang
   **Mga Environment… ▸ Bagong environment…**, at ang selector sa tabi
   nito ang nagpapalipat-lipat sa mga ito.

9. **Baligtarin ang direksyon.** Isinusulat ng
   **Mag-import… ▸ I-export ang koleksyon sa .http…** ang buong collection
   sa dialect ng REST Client para sa anumang editor o CI runner. Sadyang
   wala sa file ang auth; bawat request na may auth ay may komentong
   nagsasabi kung ano ang idadagdag muli.

## Ang iyong natutunan

- Iisang menu ang paglipat: curl / `.http` / OpenAPI / Postman / Insomnia /
  HAR papasok, `.http` palabas.
- Napupunta sa keychain ang credential na Bearer o Basic sa mismong
  pag-import, gayundin ang halaga ng variable na mukhang credential ang
  pangalan. Nagiging sikretong variable din ang API key. Ang header na
  `Authorization` sa anumang ibang scheme ay nananatiling hilera sa
  `.nmoxapi.json`, at pinapangalanan ito ng ulat ng import, kaya ikaw ang
  magpapasya bago ka mag-commit.
- Nagiging isang request ang OAuth 2, ang una sa koleksyon, na nagsa-sign in. Ipadala ito nang isang beses, at ipapadala ng mga request na nangangailangan ang token nito.
- Tinatanggihan, at sinasabi: bawat uri ng auth maliban sa Bearer, Basic, API key at OAuth 2;
  anumang script na lampas sa mga nakahandang check at mga itinatagong halaga. Hindi ini-import ang
  mga naka-save na halimbawa ng tugon at ang mga paglalarawan, at
  binibilang ang mga ito ng ulat.
- Inililista ng ulat ng import ang hindi
  nakatawid, at nananatili ito hanggang isara mo.
