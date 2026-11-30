package com.screentalk.actions

import com.screentalk.actions.PhoneAction.Media.Command
import com.screentalk.actions.PhoneAction.SystemControl.Control
import com.screentalk.actions.PhoneAction.Volume.Direction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommandRulesTest {
    private fun check(said: String, vararg expected: PhoneAction) = assertEquals(said, expected.toList(), CommandRules.match(said))

    private fun miss(said: String) = assertNull(said, CommandRules.match(said))

    private fun yt(q: String) = PhoneAction.Play(q, PhoneAction.Play.YOUTUBE)

    @Test
    fun youtubeAndSpotify() {
        check("Open YouTube and search cricket highlights", yt("cricket highlights"))
        check("Hey Jarvis, play Arijit Singh songs on YouTube.", yt("Arijit Singh songs"))
        check("search for lofi beats on youtube", yt("lofi beats"))
        check("YouTube lo cricket highlights pettu", yt("cricket highlights"))
        check("youtube pe kishore kumar ke gaane chalao", yt("kishore kumar ke gaane"))
        check("play workout mix on Spotify", PhoneAction.Play("workout mix", PhoneAction.Play.SPOTIFY))
    }

    @Test
    fun calls() {
        check("Call Mom", PhoneAction.Call("Mom"))
        check("please call my brother", PhoneAction.Call("brother"))
        check("Mom ko call karo", PhoneAction.Call("Mom"))
        check("Ravi ki call cheyyi", PhoneAction.Call("Ravi"))
        check("call 9876543210", PhoneAction.Call("9876543210"))
        miss("call me when you can tell me what time is it in tokyo")
        miss("what is a call option")
    }

    @Test
    fun messages() {
        val sms = PhoneAction.Message.SMS
        val wa = PhoneAction.Message.WHATSAPP
        check("Text Mom saying I'll be late", PhoneAction.Message("Mom", "I'll be late", sms))
        check("send a WhatsApp to Ravi saying on my way", PhoneAction.Message("Ravi", "on my way", wa))
        check("message Ravi on WhatsApp that the meeting moved", PhoneAction.Message("Ravi", "the meeting moved", wa))
        check("Ravi ko message bhejo ki main late hoon", PhoneAction.Message("Ravi", "main late hoon", sms))
        check("Ravi ki late avthundi ani whatsapp pampu", PhoneAction.Message("Ravi", "late avthundi", wa))
        check("text Mom at 9 pm saying happy birthday", PhoneAction.ScheduleMessage("Mom", "happy birthday", null, 21, 0))
        check("text Mom in 30 minutes saying call me", PhoneAction.ScheduleMessage("Mom", "call me", 30, null, null))
        miss("text Ravi") // no message: the AI asks what to say
        check("text Ravi saying hello from Jarvis", PhoneAction.Message("Ravi", "hello from Jarvis", sms))
        check("message Mom saying come home now please", PhoneAction.Message("Mom", "come home now please", sms))
        check("open WhatsApp please", PhoneAction.OpenApp("WhatsApp"))
    }

    @Test
    fun alarmsTimersReminders() {
        check("set an alarm for 7 a.m.", PhoneAction.SetAlarm(7, 0, null))
        check("alarm 6:45 pm", PhoneAction.SetAlarm(18, 45, null))
        check("wake me up at 5 30 am", PhoneAction.SetAlarm(5, 30, null))
        check("subah 7 baje ka alarm lagao", PhoneAction.SetAlarm(7, 0, null))
        check("raat 10 baje alarm lagao", PhoneAction.SetAlarm(22, 0, null))
        check("poddunna 6 ki alarm pettu", PhoneAction.SetAlarm(6, 0, null))
        check("set a timer for 5 minutes", PhoneAction.SetTimer(300, null))
        check("10 minute timer", PhoneAction.SetTimer(600, null))
        check("timer for 1 hour 30 minutes", PhoneAction.SetTimer(5400, null))
        check("remind me to call the bank in 30 minutes", PhoneAction.Remind("call the bank", 30, null, null))
        check("remind me in 10 minutes to take medicine", PhoneAction.Remind("take medicine", 10, null, null))
        check("remind me to pay rent at 5 pm", PhoneAction.Remind("pay rent", null, 17, 0))
    }

    @Test
    fun controls() {
        check("turn on the flashlight", PhoneAction.Flashlight(true))
        check("torch off", PhoneAction.Flashlight(false))
        check("torch band karo", PhoneAction.Flashlight(false))
        check("pause the music", PhoneAction.Media(Command.PAUSE))
        check("next song", PhoneAction.Media(Command.NEXT))
        check("gaana band karo", PhoneAction.Media(Command.PAUSE))
        check("paata aapu", PhoneAction.Media(Command.PAUSE))
        check("volume up", PhoneAction.Volume(Direction.UP, null))
        check("awaaz kam karo", PhoneAction.Volume(Direction.DOWN, null))
        check("set volume to 40 percent", PhoneAction.Volume(null, 40))
        check("mute", PhoneAction.Volume(Direction.MUTE, null))
        check("turn on do not disturb", PhoneAction.DoNotDisturb(true))
        check("DND off", PhoneAction.DoNotDisturb(false))
        check("take a screenshot", PhoneAction.SystemControl(Control.SCREENSHOT))
        check("go back", PhoneAction.SystemControl(Control.BACK))
        check("go home", PhoneAction.SystemControl(Control.HOME))
        check("lock the phone", PhoneAction.SystemControl(Control.LOCK))
        check("turn on wifi", PhoneAction.OpenSettings("wifi"))
        check("navigate to Charminar", PhoneAction.Navigate("Charminar"))
        check("take me home", PhoneAction.Navigate("home"))
    }

    @Test
    fun openAppsAndCompound() {
        check("open WhatsApp", PhoneAction.OpenApp("WhatsApp"))
        check("Instagram kholo", PhoneAction.OpenApp("Instagram"))
        check("Camera open cheyyi", PhoneAction.OpenApp("Camera"))
        check("open WhatsApp and set an alarm for 7 am", PhoneAction.OpenApp("WhatsApp"), PhoneAction.SetAlarm(7, 0, null))
        check("turn on the torch and play music", PhoneAction.Flashlight(true), PhoneAction.Media(Command.PLAY))
    }

    @Test
    fun messagesModesAndCalls() {
        check("read my messages", PhoneAction.ReadMessages(null, null))
        check("read my WhatsApp messages", PhoneAction.ReadMessages("WhatsApp", null))
        check("read messages from Ravi", PhoneAction.ReadMessages(null, "Ravi"))
        check("messages sunao", PhoneAction.ReadMessages(null, null))
        check("reply to Ravi saying on my way", PhoneAction.Reply("Ravi", "on my way"))
        check("I'm driving", PhoneAction.SetMode(com.screentalk.automation.Mode.DRIVING))
        check("I am in a meeting", PhoneAction.SetMode(com.screentalk.automation.Mode.MEETING))
        check("main busy hoon", PhoneAction.SetMode(com.screentalk.automation.Mode.BUSY))
        check("nenu drive chestunna", PhoneAction.SetMode(com.screentalk.automation.Mode.DRIVING))
        check("turn on sleep mode", PhoneAction.SetMode(com.screentalk.automation.Mode.SLEEP))
        check("I'm free now", PhoneAction.SetMode(com.screentalk.automation.Mode.OFF))
        check("answer the call", PhoneAction.CallControl(PhoneAction.CallControl.Command.ANSWER))
        check("hang up", PhoneAction.CallControl(PhoneAction.CallControl.Command.END))
        check("call kaato", PhoneAction.CallControl(PhoneAction.CallControl.Command.END))
    }

    @Test
    fun timeAndCalendar() {
        check("what time is it", PhoneAction.TellTime)
        check("what's the date today", PhoneAction.TellTime)
        check("time kya hua", PhoneAction.TellTime)
        check("time entha", PhoneAction.TellTime)
        check("what's on my calendar today", PhoneAction.ReadCalendar)
        check("aaj ka schedule kya hai", PhoneAction.ReadCalendar)
    }

    @Test
    fun questionsGoToTheAi() {
        miss("what's the weather in Hyderabad")
        miss("explain this page")
        miss("who won the match yesterday")
        miss("summarize this article for me")
        miss("how do I start a business")
        miss("")
    }
}
