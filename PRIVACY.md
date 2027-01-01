# Modemade Reader privacy

Modemade Reader has no account system, backend, ads, analytics or crash reporting. The sites you follow, what you have read and what you save stay on your phone. Android backup is disabled.

Reader connects only to the sites you follow or add, and to where they keep their pictures. It asks them for new articles every few hours and when you open it, and they can see what any website sees: your IP address, the time, and that the request comes from Reader and its version. Reader sends no cookies, and nothing about you or what else you read.

A plain `http` address is asked for over `https` first. Only if the site has nothing there is it loaded without encryption.

Reader gets the text of new and saved articles ahead of time, and the pictures of saved ones, so that you can read them offline. It finds the article in a page on your phone. The scripts of the page don't run, and nothing it refers to is loaded.

If you choose Try again for an article that wasn't saved in full, Reader loads its page once the way a browser does, out of sight. Its scripts run then, and the site and others it works with can see the visit, as in any browser. Android may check the address with Google Safe Browsing. Cookies and everything else the page stored are deleted right after.

When you listen to an article, its text goes to the voice chosen in Android's settings, which reads it on your phone. If that voice works over the internet, Reader uses one that is on the phone instead, where there is one. The sound is kept in Reader's cache until you stop.

A page you open in your browser is handled there like any other. If you export your sites, the file lists them and goes where you choose to save it.

Articles you have read are deleted after 30 days, and ones you never read after 90, unless you saved them or the site still lists them. If you unfollow a site, all but the saved ones are deleted at once.
